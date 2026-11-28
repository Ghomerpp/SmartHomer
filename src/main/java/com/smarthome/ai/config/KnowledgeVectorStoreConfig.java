package com.smarthome.ai.config;

import com.smarthome.ai.common.constant.KnowledgeConstants;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.redis.RedisVectorStore;
import org.springframework.boot.autoconfigure.data.redis.RedisProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.util.StringUtils;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.JedisPooled;

/**
 * Spring AI 1.0.1 的 Redis 向量库基于 Jedis，而项目默认使用 Lettuce，
 * 因此这里手动创建 JedisPooled 和 RedisVectorStore。
 */
@Configuration
public class KnowledgeVectorStoreConfig {

    @Bean("knowledgeJedisPooled")
    public JedisPooled knowledgeJedisPooled(RedisProperties redisProperties) {
        DefaultJedisClientConfig.Builder config = DefaultJedisClientConfig.builder()
                .database(redisProperties.getDatabase())
                .connectionTimeoutMillis(3000)
                .socketTimeoutMillis(5000);
        if (StringUtils.hasText(redisProperties.getUsername())) {
            config.user(redisProperties.getUsername());
        }
        if (StringUtils.hasText(redisProperties.getPassword())) {
            config.password(redisProperties.getPassword());
        }
        return new JedisPooled(
                new HostAndPort(redisProperties.getHost(), redisProperties.getPort()),
                config.build());
    }

    @Bean("knowledgeVectorStore")
    @Primary
    public VectorStore knowledgeVectorStore(JedisPooled knowledgeJedisPooled,
                                            EmbeddingModel embeddingModel) {
        return RedisVectorStore.builder(knowledgeJedisPooled, embeddingModel)
                .indexName(KnowledgeConstants.VECTOR_INDEX_NAME)
                .prefix(KnowledgeConstants.VECTOR_PREFIX)
                .initializeSchema(true)
                .build();
    }
}
