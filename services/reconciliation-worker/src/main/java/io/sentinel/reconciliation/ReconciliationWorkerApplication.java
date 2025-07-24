package io.sentinel.reconciliation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class ReconciliationWorkerApplication {
    public static void main(String[] args) {
        SpringApplication.run(ReconciliationWorkerApplication.class, args);
    }
}
