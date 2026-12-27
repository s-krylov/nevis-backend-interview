package com.nevis.search.component.embedding

import ai.djl.inference.Predictor
import ai.djl.repository.zoo.ZooModel
import com.nevis.search.error.EmbeddingException
import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import org.springframework.test.util.ReflectionTestUtils
import java.util.stream.Stream

class DjlEmbeddingProviderTest {
    private val model = mockk<ZooModel<String, FloatArray>>()
    private val predictor = mockk<Predictor<String, FloatArray>>()
    private val provider = DjlEmbeddingProvider(
        modelUrl = "test://model",
        expectedDimensions = 2,
        warmUp = false,
        lockWaitTimeoutSeconds = 1,
    )

    @Test
    fun `valid inference is returned and predictor is closed`() {
        val expected = floatArrayOf(0.1f, 0.2f)
        every { model.newPredictor() } returns predictor
        every { predictor.predict("query") } returns expected
        every { predictor.close() } just Runs
        ReflectionTestUtils.setField(provider, "model", model)

        assertArrayEquals(expected, provider.embed("query"))
        verify { predictor.close() }
    }

    @ParameterizedTest
    @MethodSource("invalidEmbeddings")
    fun `invalid inference results are rejected and predictor is closed`(embedding: FloatArray) {
        every { model.newPredictor() } returns predictor
        every { predictor.predict("query") } returns embedding
        every { predictor.close() } just Runs
        ReflectionTestUtils.setField(provider, "model", model)

        assertThrows<EmbeddingException> { provider.embed("query") }
        verify { predictor.close() }
    }

    @Test
    fun `inference failure is wrapped and predictor is closed`() {
        every { model.newPredictor() } returns predictor
        every { predictor.predict("query") } throws IllegalStateException("Inference failed")
        every { predictor.close() } just Runs
        ReflectionTestUtils.setField(provider, "model", model)

        assertThrows<EmbeddingException> { provider.embed("query") }
        verify { predictor.close() }
    }

    @Test
    fun `provider closes initialized model`() {
        every { model.close() } just Runs
        ReflectionTestUtils.setField(provider, "model", model)

        provider.close()

        verify { model.close() }
    }

    companion object {
        @JvmStatic
        fun invalidEmbeddings(): Stream<Arguments> = Stream.of(
            Arguments.of(floatArrayOf(0.1f)),
            Arguments.of(floatArrayOf(0.1f, Float.NaN)),
            Arguments.of(floatArrayOf(0.1f, Float.POSITIVE_INFINITY)),
            Arguments.of(floatArrayOf(0.1f, Float.NEGATIVE_INFINITY)),
        )
    }
}
