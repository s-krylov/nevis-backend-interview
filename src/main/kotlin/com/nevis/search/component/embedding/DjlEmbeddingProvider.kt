package com.nevis.search.component.embedding

import ai.djl.huggingface.translator.TextEmbeddingTranslatorFactory
import ai.djl.inference.Predictor
import ai.djl.repository.zoo.Criteria
import ai.djl.repository.zoo.ZooModel
import ai.djl.training.util.ProgressBar
import com.nevis.search.error.EmbeddingException
import jakarta.annotation.PostConstruct
import jakarta.annotation.PreDestroy
import org.springframework.beans.factory.annotation.Value
import org.springframework.cache.annotation.Cacheable
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Component
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantLock

@Component
@Profile("!test")
class DjlEmbeddingProvider(
    @Value("\${embedding.model-url}") private val modelUrl: String,
    @Value("\${embedding.expected-dimensions}") private val expectedDimensions: Int,
    @Value("\${embedding.warm-up}") private val warmUp: Boolean,
    @Value("\${embedding.lock-wait-timeout-seconds}") private val lockWaitTimeoutSeconds: Long,
) : EmbeddingProvider, AutoCloseable {

    private val inferenceLock = ReentrantLock(true)
    private lateinit var model: ZooModel<String, FloatArray>

    @PostConstruct
    fun initialize() {
        try {
            model = Criteria.builder()
                .setTypes(String::class.java, FloatArray::class.java)
                .optModelUrls(modelUrl)
                .optEngine("PyTorch")
                .optTranslatorFactory(TextEmbeddingTranslatorFactory())
                .optProgress(ProgressBar())
                .build()
                .loadModel()

            if (warmUp) {
                embed("embedding warm-up")
            }
        } catch (exception: Exception) {
            throw EmbeddingException("Failed to initialize the embedding model", exception)
        }
    }

    @Cacheable(cacheNames = ["embeddings"])
    override fun embed(text: String): FloatArray {
        check(::model.isInitialized) { "Embedding model is not initialized" }

        try {
            if (!inferenceLock.tryLock(lockWaitTimeoutSeconds, TimeUnit.SECONDS)) {
                throw EmbeddingException("Timed out waiting for an embedding inference slot")
            }
        } catch (exception: InterruptedException) {
            throw EmbeddingException("Interrupted while waiting for an embedding inference slot", exception)
        }

        var predictor: Predictor<String, FloatArray>? = null
        val embedding = try {
            predictor = model.newPredictor()
            predictor.predict(text)
        } catch (exception: Exception) {
            throw EmbeddingException("Embedding inference failed", exception)
        } finally {
            inferenceLock.unlock()
            predictor?.close()
        }

        if (embedding.size != expectedDimensions) {
            throw EmbeddingException(
                "Expected $expectedDimensions embedding dimensions, got ${embedding.size}",
            )
        }
        if (embedding.any { !it.isFinite() }) {
            throw EmbeddingException("Embedding model returned a non-finite value")
        }
        return embedding
    }

    @PreDestroy
    override fun close() {
        if (::model.isInitialized) {
            model.close()
        }
    }
}
