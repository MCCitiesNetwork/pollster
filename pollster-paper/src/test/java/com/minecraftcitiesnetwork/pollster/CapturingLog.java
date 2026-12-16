package com.minecraftcitiesnetwork.pollster;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/** A logger for tests: it prints nothing and keeps every record it is given. */
public final class CapturingLog {

    public final Logger logger = Logger.getAnonymousLogger();
    public final List<LogRecord> records = new ArrayList<>();

    public CapturingLog() {
        this.logger.setUseParentHandlers(false);
        this.logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { CapturingLog.this.records.add(record); }
            @Override public void flush() { }
            @Override public void close() { }
        });
    }

    /** The records at {@code level} or above. */
    public List<LogRecord> atLeast(Level level) {
        return this.records.stream().filter(r -> r.getLevel().intValue() >= level.intValue()).toList();
    }

    public List<String> messages() {
        return this.records.stream().map(LogRecord::getMessage).toList();
    }
}
