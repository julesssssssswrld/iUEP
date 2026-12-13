package com.iuep.logging;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.pattern.CompositeConverter;

/** Logback conversion word "mask": masks email addresses in whatever the pattern puts inside it. */
public class EmailMaskingConverter extends CompositeConverter<ILoggingEvent> {

    @Override
    protected String transform(ILoggingEvent event, String in) {
        return Mask.emails(in);
    }
}
