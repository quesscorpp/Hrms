package com.hrms.backend.config;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.hrms.backend.util.PiiMaskingUtil;

public class PiiMaskingLogConverter extends ClassicConverter {

    @Override
    public String convert(ILoggingEvent event) {
        if (event == null || event.getFormattedMessage() == null) {
            return "";
        }
        return PiiMaskingUtil.maskPii(event.getFormattedMessage());
    }
}