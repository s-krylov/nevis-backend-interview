package com.nevis.search.config

import com.nevis.search.config.CacheConfig
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test

class CacheConfigTest {
    @Test
    fun `embeddings cache is available`() {
        val cacheManager = CacheConfig(cacheSize = 10).cacheManager()
        val cache = cacheManager.getCache("embeddings")

        assertNotNull(cache)
        cache!!.put("query", "value")
        assertEquals("value", cache.get("query", String::class.java))
    }
}
