package org.biblioframe.server;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication(
    scanBasePackages = "org.biblioframe",
    exclude =
        org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration
            .class)
@EnableScheduling
public class BiblioFrameApplication {
  public static void main(String[] args) {
    SpringApplication.run(BiblioFrameApplication.class, args);
  }
}
