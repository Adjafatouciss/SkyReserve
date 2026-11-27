package com.example.reservation_billets1;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling // tâches planifiées (ex. : dates des vols de démo)
public class ReservationBillets1Application {

    public static void main(String[] args) {
        SpringApplication.run(ReservationBillets1Application.class, args);
    }

}
