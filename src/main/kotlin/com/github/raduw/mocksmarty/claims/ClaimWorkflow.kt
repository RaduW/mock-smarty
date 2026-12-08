package com.github.raduw.mocksmarty.claims

import com.github.raduw.mocksmarty.MockSmartyProperties
import io.temporal.activity.ActivityInterface
import io.temporal.activity.ActivityOptions
import io.temporal.client.WorkflowClient
import io.temporal.client.WorkflowClientOptions
import io.temporal.client.WorkflowOptions
import io.temporal.serviceclient.WorkflowServiceStubs
import io.temporal.serviceclient.WorkflowServiceStubsOptions
import io.temporal.worker.WorkerFactory
import io.temporal.workflow.Workflow
import io.temporal.workflow.WorkflowInterface
import io.temporal.workflow.WorkflowMethod
import org.slf4j.LoggerFactory
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import org.springframework.transaction.support.TransactionSynchronization
import org.springframework.transaction.support.TransactionSynchronizationManager
import java.time.Duration

/**
 * The workflow that takes a new claim through intake, run by Temporal (compose.yaml's `temporal`): register the
 * claim, wait a little (a durable timer, so the run is visibly in progress), then notify its handler. One run
 * per claim, with the id `claim-<claim number>` (e.g. `claim-CL-2026-112061`).
 */
@WorkflowInterface
interface ClaimWorkflow {
    @WorkflowMethod
    fun intake(claimNumber: String)
}

/** The steps of [ClaimWorkflow]; each writes a log line. */
@ActivityInterface
interface ClaimActivities {
    fun registerClaim(claimNumber: String)

    fun notifyHandler(claimNumber: String)
}

/** Temporal creates one per run (it needs a constructor without arguments). */
class ClaimWorkflowImpl : ClaimWorkflow {
    private val activities = Workflow.newActivityStub(
        ClaimActivities::class.java,
        ActivityOptions.newBuilder().setStartToCloseTimeout(Duration.ofSeconds(30)).build(),
    )

    override fun intake(claimNumber: String) {
        activities.registerClaim(claimNumber)
        Workflow.sleep(INTAKE_PAUSE)
        activities.notifyHandler(claimNumber)
    }
}

class ClaimActivitiesImpl : ClaimActivities {
    private val log = LoggerFactory.getLogger(javaClass)

    override fun registerClaim(claimNumber: String) = log.info("Registered claim {} for intake", claimNumber)

    override fun notifyHandler(claimNumber: String) = log.info("Notified the handler of claim {}", claimNumber)
}

/** How long [ClaimWorkflow] waits between its two steps. */
private val INTAKE_PAUSE: Duration = Duration.ofSeconds(20)

/** The Temporal client and worker of smarty-claims, when `mock-smarty.temporal.enabled` (application-claims.yaml). */
@Configuration
@ConditionalOnBooleanProperty(TEMPORAL_ENABLED)
class TemporalConfig {
    /** Connects lazily: smarty-claims starts even while Temporal doesn't answer yet. */
    @Bean(destroyMethod = "shutdown")
    fun workflowServiceStubs(properties: MockSmartyProperties): WorkflowServiceStubs =
        WorkflowServiceStubs.newServiceStubs(
            WorkflowServiceStubsOptions.newBuilder().setTarget(properties.temporal.target).build(),
        )

    @Bean
    fun workflowClient(stubs: WorkflowServiceStubs, properties: MockSmartyProperties): WorkflowClient =
        WorkflowClient.newInstance(
            stubs,
            WorkflowClientOptions.newBuilder().setNamespace(properties.temporal.namespace).build(),
        )

    @Bean(destroyMethod = "shutdown")
    fun workerFactory(client: WorkflowClient, properties: MockSmartyProperties): WorkerFactory =
        WorkerFactory.newInstance(client).apply {
            newWorker(properties.temporal.taskQueue).apply {
                registerWorkflowImplementationTypes(ClaimWorkflowImpl::class.java)
                registerActivitiesImplementations(ClaimActivitiesImpl())
            }
        }
}

/** Starts the [ClaimWorkflow] of new claims, and the worker that runs them once the application is ready. */
@Component
@ConditionalOnBooleanProperty(TEMPORAL_ENABLED)
class ClaimWorkflows(
    private val client: WorkflowClient,
    private val workers: WorkerFactory,
    private val properties: MockSmartyProperties,
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @EventListener(ApplicationReadyEvent::class)
    fun startWorker() {
        workers.start()
        log.info("Temporal worker on task queue {} of namespace {} ({})", properties.temporal.taskQueue,
            properties.temporal.namespace, properties.temporal.target)
    }

    /**
     * Starts the claim's workflow once the current transaction has committed (right away without one), so that
     * no run is started for a claim that was rolled back. If Temporal can't be reached, the claim stays created
     * and the error is logged.
     */
    fun startAfterCommit(claimNumber: String) {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(object : TransactionSynchronization {
                override fun afterCommit() = start(claimNumber)
            })
        } else {
            start(claimNumber)
        }
    }

    fun start(claimNumber: String) {
        val id = "claim-$claimNumber"
        try {
            val options = WorkflowOptions.newBuilder().setWorkflowId(id).setTaskQueue(properties.temporal.taskQueue).build()
            val execution = client.newUntypedWorkflowStub(ClaimWorkflow::class.simpleName!!, options).start(claimNumber)
            log.info("Started workflow {} (run {})", id, execution.runId)
        } catch (e: Exception) {
            log.error("Could not start workflow {}", id, e)
        }
    }
}

/** Set by application-claims.yaml: smarty-claims runs its claims through Temporal. */
const val TEMPORAL_ENABLED = "mock-smarty.temporal.enabled"
