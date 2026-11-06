package com.github.raduw.mocksmarty.common

import jakarta.validation.ConstraintViolationException
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ProblemDetail
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.WebRequest
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler

/**
 * Validation errors say which fields are wrong: `detail` lists them, `errors` maps each field (or request
 * parameter) to its messages. Other errors keep Spring's problem JSON.
 */
@RestControllerAdvice
class ValidationErrors : ResponseEntityExceptionHandler() {

    override fun handleMethodArgumentNotValid(
        ex: MethodArgumentNotValidException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any>? {
        val errors = ex.bindingResult.fieldErrors.groupBy({ it.field }, { it.defaultMessage ?: "invalid" })
        return ResponseEntity.badRequest().body(problem(errors))
    }

    /** Invalid request parameters (`@Min`, `@Max`, … on controller methods). */
    @ExceptionHandler(ConstraintViolationException::class)
    fun constraintViolation(ex: ConstraintViolationException): ProblemDetail =
        problem(ex.constraintViolations.groupBy({ it.propertyPath.toString().substringAfterLast('.') }, { it.message }))

    private fun problem(errors: Map<String, List<String>>) =
        ProblemDetail.forStatusAndDetail(
            HttpStatus.BAD_REQUEST,
            "Invalid request: " + errors.entries.joinToString("; ") { (field, messages) -> "$field ${messages.joinToString(", ")}" },
        ).apply { setProperty("errors", errors) }
}
