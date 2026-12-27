package com.nevis.search.config

import com.github.benmanes.caffeine.cache.Caffeine
import org.springframework.beans.factory.annotation.Value
import org.springframework.cache.CacheManager
import org.springframework.cache.annotation.EnableCaching
import org.springframework.cache.caffeine.CaffeineCacheManager
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
@EnableCaching
class CacheConfig(
    @Value("\${embedding.cache-size}") private val cacheSize: Int,
) {
    @Bean
    fun cacheManager(): CacheManager = CaffeineCacheManager("embeddings").apply {
        setCaffeine(Caffeine.newBuilder().maximumSize(cacheSize.toLong()))
    }
}