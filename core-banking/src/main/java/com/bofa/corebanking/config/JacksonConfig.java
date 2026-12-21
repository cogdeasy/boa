package com.bofa.corebanking.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.Module;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;

@Configuration
public class JacksonConfig {

    /**
     * A SQL DATE column is a calendar date with no zone: write it as read (yyyy-MM-dd). Jackson 2.9+
     * would otherwise apply the property's {@code @JsonFormat} time zone to the JDBC driver's
     * JVM-zone midnight and shift the date by a day whenever the JVM is not on Eastern time.
     */
    @Bean
    public Module sqlDateModule() {
        SimpleModule module = new SimpleModule("sql-date");
        module.addSerializer(java.sql.Date.class, new StdSerializer<java.sql.Date>(java.sql.Date.class) {
            @Override
            public void serialize(java.sql.Date value, JsonGenerator gen, SerializerProvider provider) throws IOException {
                gen.writeString(value.toString());
            }
        });
        return module;
    }
}
