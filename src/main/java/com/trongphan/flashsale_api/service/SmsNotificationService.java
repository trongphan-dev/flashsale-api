package com.trongphan.flashsale_api.service;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

@Service
@Profile("prod")
public class SmsNotificationService implements NotificationService {
    @Override
    public String send(String to, String message) {
        return "[EMAIL] sent to dev prod";
    }
}
