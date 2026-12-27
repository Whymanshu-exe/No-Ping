
package com.notification;


import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

//annotation tells spring boot this is the main application class
@SpringBootApplication
public class NotificationEngineApplication{
    public static void main(String[] args){

//starts spring boot appication and its embedded web server
        SpringApplication.run(
                NotificationEngineApplication.class,
                args
        );
    }
}

//by default application runs on port 8080