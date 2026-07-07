package com.trongphan.flashsale_api.service;

import org.springframework.stereotype.Service;

@Service
public class EmailNotificationService implements NotificationService {
    @Override
    public String send(String to, String message) {
        return "[EMAIL] sent to dev env";
    }
}
