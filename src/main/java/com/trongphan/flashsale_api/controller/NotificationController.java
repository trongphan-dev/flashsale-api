package com.trongphan.flashsale_api.controller;

import com.trongphan.flashsale_api.service.EmailNotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/v1/noti")
@RequiredArgsConstructor
public class NotificationController {

    private final EmailNotificationService emailNotificationService;

    @GetMapping("/notify")
    public String notify(@RequestParam String to) {
        return emailNotificationService.send(to, "Flash sale starts at 9PM!");
    }
}
