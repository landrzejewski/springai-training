package pl.training.springai.tools;

import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.logging.Logger;

public class DateTime {

    private final Logger logger = Logger.getLogger(DateTime.class.getName());

    /**
     * {@code returnDirect}: the result goes straight to the caller, without another model call.
     * {@code ToolContext} is filled in by the application and is not visible to the model.
     */
    @Tool(description = "Get the current date and time in the user's timezone", returnDirect = true)
    public String getCurrentTime(ToolContext toolContext) {
        logger.info("Context: " +  toolContext.getContext());
        logger.info("Tool: Get the current date and time in the user's timezone");
        return LocalDateTime.now().toString();
    }

    /**
     * The model decides when to call a tool and with what arguments based only on these descriptions.
     */
    @Tool(description = "Get the current date and time in the specified timezone")
    public String getCurrentTimeWithTimeZone(@ToolParam(description = "The IANA timezone identifier, e.g. 'Europe/Warsaw', 'America/New_York', 'Asia/Tokyo'") String timeZone) {
        logger.info("Tool: Get the current date and time in the specified timezone");
        try {
            var zoneId = ZoneId.of(timeZone);
            var dateTime = ZonedDateTime.now(zoneId);
            return dateTime.toString();
        } catch (Exception ex) {
            return "Invalid timezone: " + timeZone;
        }
    }

}
