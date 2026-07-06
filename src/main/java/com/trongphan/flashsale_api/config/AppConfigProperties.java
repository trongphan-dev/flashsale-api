package com.trongphan.flashsale_api.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@ConfigurationProperties(prefix = "flashsale")
@Validated
public record AppConfigProperties(
        @NotBlank
        String version,

        @DefaultValue("dev")
        String environment,

        @NotNull @Valid
        Feature feature,

        @NotNull @Valid
        Api api
) {
    public record Feature(
            @DefaultValue("false")
            boolean flashSaleEnabled,

            @Min(1) @Max(100)
            int maxOrderPerUser
    ){}
    public record Api(
            @Positive
            int rateLimitPerSecond
    ){}
}
