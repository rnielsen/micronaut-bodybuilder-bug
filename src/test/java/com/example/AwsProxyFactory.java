package com.example;

import io.micronaut.context.ApplicationContext;
import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Factory;
import io.micronaut.function.aws.proxy.payload1.ApiGatewayProxyRequestEventFunction;
import jakarta.inject.Singleton;

@Factory
public class AwsProxyFactory {
    @Bean
    @Singleton
    ApiGatewayProxyRequestEventFunction apiGatewayProxyRequestEventFunction(ApplicationContext applicationContext) {
        return new ApiGatewayProxyRequestEventFunction(applicationContext);
    }
}
