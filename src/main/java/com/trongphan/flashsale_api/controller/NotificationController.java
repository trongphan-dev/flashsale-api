package com.trongphan.flashsale_api.controller;

import com.trongphan.flashsale_api.service.NotificationService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/v1/noti")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    @GetMapping("/notify")
    public String notify(@RequestParam String to) {
        return notificationService.send(to, "Flash sale starts at 9PM!");
    }
}
