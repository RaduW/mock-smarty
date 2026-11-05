package com.github.raduw.mocksmarty

import org.slf4j.LoggerFactory
import org.springframework.boot.ApplicationRunner
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import software.amazon.awssdk.auth.credentials.AwsBasicCredentials
import software.amazon.awssdk.auth.credentials.StaticCredentialsProvider
import software.amazon.awssdk.core.exception.SdkException
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.s3.S3Client
import software.amazon.awssdk.services.s3.model.BucketAlreadyOwnedByYouException
import software.amazon.awssdk.services.s3.model.NoSuchBucketException

/** S3 client for RustFS (or MinIO): path-style URLs (`http://rustfs:9000/<bucket>/<key>`), static credentials. */
@Configuration
class S3Config {
    private val log = LoggerFactory.getLogger(javaClass)

    @Bean
    fun s3Client(properties: MockSmartyProperties): S3Client {
        val s3 = properties.s3
        return S3Client.builder()
            .endpointOverride(s3.endpoint)
            .region(Region.of(s3.region))
            .credentialsProvider(StaticCredentialsProvider.create(AwsBasicCredentials.create(s3.accessKey, s3.secretKey)))
            .forcePathStyle(true)
            .build()
    }

    /**
     * Creates the bucket if it doesn't exist. The storage may still be starting, so it retries for a while;
     * several instances may try at once, which is fine.
     */
    @Bean
    fun createBucket(s3Client: S3Client, properties: MockSmartyProperties) = ApplicationRunner {
        val bucket = properties.s3.bucket
        repeat(BUCKET_ATTEMPTS) { attempt ->
            try {
                try {
                    s3Client.headBucket { it.bucket(bucket) }
                } catch (_: NoSuchBucketException) {
                    s3Client.createBucket { it.bucket(bucket) }
                    log.info("Created bucket {}", bucket)
                }
                return@ApplicationRunner
            } catch (_: BucketAlreadyOwnedByYouException) {
                return@ApplicationRunner // another instance was faster
            } catch (e: SdkException) {
                log.info("S3 not reachable yet (attempt {} of {}): {}", attempt + 1, BUCKET_ATTEMPTS, e.message)
                Thread.sleep(2_000)
            }
        }
        error("Could not reach S3 at ${properties.s3.endpoint} to create bucket $bucket")
    }

    private companion object {
        const val BUCKET_ATTEMPTS = 15
    }
}
