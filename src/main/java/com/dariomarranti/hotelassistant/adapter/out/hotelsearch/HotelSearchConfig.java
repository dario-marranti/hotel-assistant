package com.dariomarranti.hotelassistant.adapter.out.hotelsearch;

import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;

@Configuration
@EnableConfigurationProperties(HotelSearchProperties.class)
public class HotelSearchConfig {

    @Bean
    HotelSearchGateway hotelSearchGateway(HotelSearchProperties props) {
        HttpClient http = HttpClient.newBuilder()
                .connectTimeout(props.connectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(props.readTimeout());

        RestClient restClient = RestClient.builder()
                .baseUrl(props.baseUrl())
                .requestFactory(factory)
                .build();
        return new HotelSearchRestAdapter(restClient, props.maxAttempts(), props.retryBackoff());
    }
}
