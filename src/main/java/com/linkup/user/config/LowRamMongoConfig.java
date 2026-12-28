package com.linkup.user.config;

import com.mongodb.MongoClientSettings;
import org.springframework.boot.autoconfigure.mongo.MongoClientSettingsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.TimeUnit;

/** Caps Mongo driver pools/threads for a 512 MB single-instance deployment. */
@Configuration
public class LowRamMongoConfig {
    @Bean
    MongoClientSettingsBuilderCustomizer lowRamMongoSettings() {
        return builder -> builder
                .applyToConnectionPoolSettings(pool -> pool
                        .maxSize(5)
                        .minSize(0)
                        .maxWaitTime(10, TimeUnit.SECONDS)
                        .maxConnectionIdleTime(60, TimeUnit.SECONDS)
                        .maxConnectionLifeTime(5, TimeUnit.MINUTES))
                .applyToSocketSettings(socket -> socket
                        .connectTimeout(10, TimeUnit.SECONDS)
                        .readTimeout(20, TimeUnit.SECONDS))
                .applyToClusterSettings(cluster -> cluster
                        .serverSelectionTimeout(10, TimeUnit.SECONDS));
    }
}
