package com.seatpulse;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class SeatpulseApplication {
    public static void main(String[] args) {
        SpringApplication.run(SeatpulseApplication.class, args);
    }
}