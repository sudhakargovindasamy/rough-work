package com.universaldatabasegateway;

import com.universaldatabasegateway.cli.RecoveryCli;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
public class UniversalDatabaseGatewayApplication {

    public static void main(String[] args) {
        if (RecoveryCli.tryHandle(args)) {
            return;
        }
        SpringApplication.run(UniversalDatabaseGatewayApplication.class, args);
    }
}
