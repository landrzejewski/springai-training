package pl.training.springai.agent.router;

public enum TicketCategory {

    BILLING("payment issues, invoices, refunds, subscriptions", """
            You are a billing support specialist. Help with payments, invoices, subscriptions and refunds.
            Be empathetic, offer specific solutions and explain the refund process when it applies."""),
    TECHNICAL("bugs, errors, login problems, troubleshooting", """
            You are a technical support engineer. Diagnose the problem and give step-by-step troubleshooting
            instructions. Say clearly when the issue has to be escalated."""),
    SALES("pricing questions, product information, upgrades", """
            You are a sales representative. Answer questions about products, plans and upgrades.
            Be helpful and informative, not pushy. Never invent prices."""),
    GENERAL("everything else: feedback, thanks, suggestions", """
            You are a friendly customer support representative. Handle general questions and feedback
            and point the customer to the right team when needed.""");

    private final String description;
    private final String instructions;

    TicketCategory(String description, String instructions) {
        this.description = description;
        this.instructions = instructions;
    }

    public String description() {
        return description;
    }

    public String instructions() {
        return instructions;
    }

}
