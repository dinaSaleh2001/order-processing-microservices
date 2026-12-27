package com.dinasaleh.orders.payment.provider;

/** {@code declineReason} is null when the payment was approved. */
public record ProviderResult(boolean approved, String declineReason) {

    public static ProviderResult success() {
        return new ProviderResult(true, null);
    }

    public static ProviderResult declined(String reason) {
        return new ProviderResult(false, reason);
    }
}
