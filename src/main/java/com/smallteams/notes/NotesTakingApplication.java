package com.smallteams.notes;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class NotesTakingApplication {

    public static void main(String[] args) {
        SpringApplication.run(NotesTakingApplication.class, args);
    }
}
