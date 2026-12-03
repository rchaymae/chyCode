package com.chycode;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class ChyCodeApplication {

    public static void main(String[] args) {
        SpringApplication.run(ChyCodeApplication.class, args);
    }
}
