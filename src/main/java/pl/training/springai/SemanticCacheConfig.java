package pl.training.springai;

import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.redis.cache.semantic.DefaultSemanticCache;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import redis.clients.jedis.RedisClient;

/**
 * Semantic cache in Redis: a question with a similar enough meaning gets the stored answer without calling the model.
 * The beans are {@code @Lazy}, so the application also starts without Redis; only the cache example needs it.
 */
@Configuration
public class SemanticCacheConfig {

    @Lazy
    @Bean(destroyMethod = "close")
    public RedisClient semanticCacheRedisClient(@Value("${semantic-cache.redis-url}") String redisUrl) {
        return RedisClient.create(redisUrl);
    }

    /**
     * The threshold decides when two questions count as the same. Too low returns answers to different questions,
     * too high makes the cache miss on simple rewording.
     */
    @Lazy
    @Bean
    public DefaultSemanticCache semanticCache(RedisClient redisClient, EmbeddingModel embeddingModel,
                                              @Value("${semantic-cache.similarity-threshold}") double similarityThreshold) {
        return DefaultSemanticCache.builder()
                .jedisClient(redisClient)
                .embeddingModel(embeddingModel)
                .similarityThreshold(similarityThreshold)
                .build();
    }

}
