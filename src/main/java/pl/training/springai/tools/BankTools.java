package pl.training.springai.tools;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * Tools with a side effect. The model chooses the arguments, so they are validated like any other external input.
 */
public class BankTools {

    private static final Logger LOGGER = LoggerFactory.getLogger(BankTools.class);

    private final Map<String, BigDecimal> accounts = new HashMap<>(Map.of(
            "PL01-CHECKING", new BigDecimal("12500.00"),
            "PL02-SAVINGS", new BigDecimal("40000.00")));

    @Tool(description = "Get the balance of a bank account in PLN")
    public synchronized String getBalance(@ToolParam(description = "Account number, e.g. PL01-CHECKING") String account) {
        LOGGER.info("[TOOL] getBalance(account={})", account);
        var balance = accounts.get(account);
        return balance == null ? "Unknown account " + account : balance.toPlainString() + " PLN";
    }

    /**
     * {@code requiresConfirmation} stops the tool loop before this method runs, see {@code ToolConfirmationController}.
     */
    @Tool(description = "Transfer money between two bank accounts", requiresConfirmation = true)
    public synchronized String transferMoney(@ToolParam(description = "Source account number") String from,
                                             @ToolParam(description = "Target account number") String to,
                                             @ToolParam(description = "Amount in PLN, greater than zero") BigDecimal amount) {
        LOGGER.info("[TOOL] transferMoney(from={}, to={}, amount={})", from, to, amount);
        if (!accounts.containsKey(from) || !accounts.containsKey(to)) {
            // Errors are returned as text, so the model can explain them to the user or correct the arguments
            return "Unknown account";
        }
        if (from.equals(to)) {
            return "Source and target accounts must be different";
        }
        if (amount.signum() <= 0) {
            return "The amount must be greater than zero";
        }
        if (accounts.get(from).compareTo(amount) < 0) {
            return "Insufficient funds on " + from;
        }
        accounts.merge(from, amount, BigDecimal::subtract);
        accounts.merge(to, amount, BigDecimal::add);
        return "Transferred %s PLN from %s to %s".formatted(amount.toPlainString(), from, to);
    }

}
