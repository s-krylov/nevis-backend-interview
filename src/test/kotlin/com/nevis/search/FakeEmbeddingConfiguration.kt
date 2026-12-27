package com.nevis.search

import com.nevis.search.component.embedding.EmbeddingProvider
import org.springframework.boot.test.context.TestConfiguration
import org.springframework.context.annotation.Bean

@TestConfiguration
class FakeEmbeddingConfiguration {
    @Bean
    fun embeddingProvider(): EmbeddingProvider = object : EmbeddingProvider {
        override fun embed(text: String): FloatArray = FloatArray(384) { 1.0f }
    }
}
