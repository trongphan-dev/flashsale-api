package com.trongphan.flashsale_api.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "outbox")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Outbox {
    @Id
    private UUID id;

    private String topic;

    private String msgKey;

    @Column(columnDefinition = "jsonb")
    private String payload;

    private Instant createdAt;

    private Instant publishedAt;
}
