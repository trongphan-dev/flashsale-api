package com.trongphan.flashsale_api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cache.annotation.EnableCaching;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableCaching
public class FlashsaleApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashsaleApiApplication.class, args);
    }
}
