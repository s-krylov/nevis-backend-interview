package com.nevis.search.rest

import com.nevis.search.error.ClientNotFoundException
import com.nevis.search.error.EmbeddingException
import com.nevis.search.generated.model.ErrorResponse
import jakarta.validation.ConstraintViolationException
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.web.bind.MissingServletRequestParameterException
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.method.annotation.HandlerMethodValidationException
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException

@RestControllerAdvice
class GlobalExceptionHandler {

    @ExceptionHandler(ClientNotFoundException::class)
    fun notFound(exception: ClientNotFoundException): ResponseEntity<ErrorResponse> =
        error(HttpStatus.NOT_FOUND, "client_not_found", exception.message ?: "Client was not found")

    @ExceptionHandler(
        MethodArgumentNotValidException::class,
        ConstraintViolationException::class,
        HandlerMethodValidationException::class,
    )
    fun beanValidation(exception: Exception): ResponseEntity<ErrorResponse> {
        val message = when (exception) {
            is MethodArgumentNotValidException -> exception.bindingResult.fieldErrors
                .joinToString("; ") { "${it.field}: ${it.defaultMessage}" }
            else -> "Request validation failed"
        }
        return error(HttpStatus.BAD_REQUEST, "validation_error", message)
    }

    @ExceptionHandler(
        HttpMessageNotReadableException::class,
        MissingServletRequestParameterException::class,
        MethodArgumentTypeMismatchException::class,
    )
    fun malformedRequest(exception: Exception): ResponseEntity<ErrorResponse> =
        error(HttpStatus.BAD_REQUEST, "bad_request", "Malformed HTTP request")

    @ExceptionHandler(EmbeddingException::class)
    fun embeddingUnavailable(exception: EmbeddingException): ResponseEntity<ErrorResponse> {
        logger.error("Embedding inference failed", exception)
        return error(
            HttpStatus.SERVICE_UNAVAILABLE,
            "embedding_unavailable",
            "Embedding inference is unavailable",
        )
    }

    @ExceptionHandler(Exception::class)
    fun unexpected(exception: Exception): ResponseEntity<ErrorResponse> {
        logger.error("Unhandled request failure", exception)
        return error(HttpStatus.INTERNAL_SERVER_ERROR, "internal_error", "Internal server error")
    }

    private fun error(status: HttpStatus, code: String, message: String): ResponseEntity<ErrorResponse> =
        ResponseEntity.status(status).body(ErrorResponse(code = code, message = message))

    companion object {
        private val logger = LoggerFactory.getLogger(GlobalExceptionHandler::class.java)
    }
}
