package com.example.backend.config;

import com.example.backend.dto.TreeNodeDto;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;

@Configuration
public class RedisConfig {

    /**
     * Dedicated RedisTemplate for repository tree caching.
     * Keys   → plain String (StringRedisSerializer)
     * Values → TreeNodeDto JSON (Jackson2JsonRedisSerializer)
     *
     * Jackson2JsonRedisSerializer<TreeNodeDto> binds directly to TreeNodeDto.class,
     * ensuring JSON objects are deserialized directly into TreeNodeDto instances
     * instead of generic LinkedHashMaps.
     */
    @Bean
    public RedisTemplate<String, TreeNodeDto> treeRedisTemplate(RedisConnectionFactory connectionFactory) {
        ObjectMapper mapper = JsonMapper.builder()
                .addModule(new JavaTimeModule())
                .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
                .build();

        Jackson2JsonRedisSerializer<TreeNodeDto> jsonSerializer =
                new Jackson2JsonRedisSerializer<>(TreeNodeDto.class);

        RedisTemplate<String, TreeNodeDto> template = new RedisTemplate<>();
        template.setConnectionFactory(connectionFactory);
        template.setKeySerializer(new StringRedisSerializer());
        template.setValueSerializer(jsonSerializer);
        template.setHashKeySerializer(new StringRedisSerializer());
        template.setHashValueSerializer(jsonSerializer);
        return template;
    }
}
