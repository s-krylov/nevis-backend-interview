package com.nevis.search.error

import java.util.UUID

class ClientNotFoundException(clientId: UUID) :
    RuntimeException("Client $clientId was not found")

class EmbeddingException(message: String, cause: Throwable? = null) :
    RuntimeException(message, cause)
