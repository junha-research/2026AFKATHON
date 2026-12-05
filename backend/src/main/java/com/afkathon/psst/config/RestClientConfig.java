package com.afkathon.psst.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Configuration
public class RestClientConfig {

    @Bean
    public RestClient geminiRestClient(RestClient.Builder builder, AppProperties appProperties) {
        AppProperties.Gemini gemini = appProperties.getAi().getGemini();
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(gemini.getConnectTimeoutMs()))
                .version(HttpClient.Version.HTTP_2)
                .build();

        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(Duration.ofMillis(gemini.getReadTimeoutMs()));

        return builder
                .baseUrl(gemini.getBaseUrl())
                .requestFactory(requestFactory)
                .build();
    }
}
