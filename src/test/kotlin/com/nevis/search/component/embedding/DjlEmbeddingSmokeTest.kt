package com.nevis.search.component.embedding

import com.nevis.search.component.embedding.DjlEmbeddingProvider
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable
import kotlin.math.sqrt

@EnabledIfEnvironmentVariable(named = "RUN_MODEL_TESTS", matches = "true")
class DjlEmbeddingSmokeTest {
    @Test
    fun `model runs inside the JVM and returns 384 dimensions`() {
        val provider = DjlEmbeddingProvider(
            modelUrl = "djl://ai.djl.huggingface.pytorch/sentence-transformers/all-MiniLM-L6-v2",
            expectedDimensions = 384,
            warmUp = false,
            lockWaitTimeoutSeconds = 30,
        )
        try {
            provider.initialize()
            val embedding = provider.embed("address proof")
            val utilityBill = provider.embed(
                "Utility bill\nElectricity bill confirming the residential address",
            )
            val unrelated = provider.embed("Chocolate cake recipe with butter and sugar")
            assertEquals(384, embedding.size)
            assertTrue(embedding.all { it.isFinite() })
            assertTrue(cosineSimilarity(embedding, utilityBill) > cosineSimilarity(embedding, unrelated))
        } finally {
            provider.close()
        }
    }

    private fun cosineSimilarity(left: FloatArray, right: FloatArray): Double {
        require(left.size == right.size)
        var dot = 0.0
        var leftNorm = 0.0
        var rightNorm = 0.0
        left.indices.forEach { index ->
            dot += left[index] * right[index]
            leftNorm += left[index] * left[index]
            rightNorm += right[index] * right[index]
        }
        return dot / (sqrt(leftNorm) * sqrt(rightNorm))
    }
}
