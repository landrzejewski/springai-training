package pl.training.springai.tools;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class BankToolsTest {

    private final BankTools bankTools = new BankTools();

    @Test
    void transfersMoney() {
        bankTools.transferMoney("PL01-CHECKING", "PL02-SAVINGS", new BigDecimal("500.00"));

        assertThat(bankTools.getBalance("PL01-CHECKING")).isEqualTo("12000.00 PLN");
        assertThat(bankTools.getBalance("PL02-SAVINGS")).isEqualTo("40500.00 PLN");
    }

    @ParameterizedTest
    @CsvSource({
            "PL01-CHECKING, PL02-SAVINGS, -10",
            "PL01-CHECKING, PL02-SAVINGS, 0",
            "PL01-CHECKING, PL02-SAVINGS, 12500.01",
            "PL01-CHECKING, PL01-CHECKING, 10",
            "PL01-CHECKING, UNKNOWN, 10"
    })
    void rejectsInvalidTransfer(String from, String to, BigDecimal amount) {
        bankTools.transferMoney(from, to, amount);

        assertThat(bankTools.getBalance("PL01-CHECKING")).isEqualTo("12500.00 PLN");
        assertThat(bankTools.getBalance("PL02-SAVINGS")).isEqualTo("40000.00 PLN");
    }

}
