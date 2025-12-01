package com.example.InternetDB_system;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class InternetDbSystemApplication {

	public static void main(String[] args) {
		SpringApplication.run(InternetDbSystemApplication.class, args);
	}

}
