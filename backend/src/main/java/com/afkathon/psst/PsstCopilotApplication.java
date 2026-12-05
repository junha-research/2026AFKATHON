package com.afkathon.psst;

import com.afkathon.psst.config.AppProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;

@SpringBootApplication
@EnableConfigurationProperties(AppProperties.class)
public class PsstCopilotApplication {

    public static void main(String[] args) {
        SpringApplication.run(PsstCopilotApplication.class, args);
    }
}
