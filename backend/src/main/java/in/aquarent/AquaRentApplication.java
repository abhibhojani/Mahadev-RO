package in.aquarent;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
public class AquaRentApplication {
    public static void main(String[] args) {
        SpringApplication.run(AquaRentApplication.class, args);
    }
}
