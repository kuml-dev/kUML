// exception-handler-payment.kuml.kts — UML 2.5.1 exception handler (wave D1).
// "Charge card" is protected: if it raises a PaymentError or a Timeout, "Refund and notify" runs instead.
// The exception object arrives at the input pin "error" of the handler body.

activityDiagram(name = "Payment with handler") {
    activity(name = "Pay") {
        val charge = action(name = "Charge card")
        val recover =
            action(name = "Refund and notify") {
                inputPin("error", type = "PaymentError")
            }
        exceptionHandler(charge, recover, listOf("PaymentError", "Timeout"))
    }
}
