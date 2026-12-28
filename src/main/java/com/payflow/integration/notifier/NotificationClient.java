package com.payflow.integration.notifier;

import com.payflow.messaging.TransferCompletedMessage;

public interface NotificationClient {

    void sendTransferReceivedNotification(TransferCompletedMessage message);
}
