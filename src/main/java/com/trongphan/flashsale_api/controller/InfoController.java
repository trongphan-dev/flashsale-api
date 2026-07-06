package com.trongphan.flashsale_api.controller;

import com.trongphan.flashsale_api.config.AppConfigProperties;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class InfoController {

    private final AppConfigProperties appConfigProperties;

    @GetMapping("/info")
    public AppConfigProperties getInfo() {
        return this.appConfigProperties;
    }
}
