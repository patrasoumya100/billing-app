package com.example.billing;

import com.example.billing.launch.DesktopStart;
import com.example.billing.licence.Brand;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.Arrays;

@SpringBootApplication
public class BillingApplication {
    public static void main(String[] args) {
        boolean desktop = Arrays.asList(args).contains(DesktopStart.OPTION);
        if (desktop && !DesktopStart.prepare()) {
            System.exit(0);
        }
        var context = SpringApplication.run(BillingApplication.class, args);
        if (desktop) {
            DesktopStart.openBrowser();
            System.out.println(context.getBean(Brand.class).getName() + " is running. Keep this window open; closing it stops the app.");
        }
    }
}
