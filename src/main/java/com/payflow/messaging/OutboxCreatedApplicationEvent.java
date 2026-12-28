package com.payflow.messaging;

import java.util.UUID;

public record OutboxCreatedApplicationEvent(UUID outboxEventId) {
}
