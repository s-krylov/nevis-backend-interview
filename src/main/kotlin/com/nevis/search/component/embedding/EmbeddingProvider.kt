package com.nevis.search.component.embedding

interface EmbeddingProvider {
    fun embed(text: String): FloatArray
}
