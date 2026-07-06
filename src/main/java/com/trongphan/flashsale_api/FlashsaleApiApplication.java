package com.trongphan.flashsale_api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

import java.util.HashMap;
import java.util.Map;
import java.util.Stack;

@SpringBootApplication
@ConfigurationPropertiesScan
public class FlashsaleApiApplication {

	public static void main(String[] args) {
		SpringApplication.run(FlashsaleApiApplication.class, args);
	}
}
