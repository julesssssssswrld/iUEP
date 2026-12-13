package com.iuep.email;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.pattern.CompositeConverter;

import java.util.regex.Pattern;

/** Logback conversion word "mask": masks email addresses in whatever the pattern puts inside it. */
public class EmailMaskingConverter extends CompositeConverter<ILoggingEvent> {

    private static final Pattern EMAIL = Pattern.compile(
            "([A-Za-z0-9._%+'-])[A-Za-z0-9._%+'-]*@([A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+)");

    @Override
    protected String transform(ILoggingEvent event, String in) {
        return EMAIL.matcher(in).replaceAll("$1***@$2");
    }
}
