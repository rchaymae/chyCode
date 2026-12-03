package com.chycode.spec;

import com.fasterxml.jackson.annotation.JsonValue;
import java.util.Locale;

/** The three spec documents, in the order they are written. */
public enum SpecKind {
    REQUIREMENTS, DESIGN, TASKS;

    @JsonValue
    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Where the spec lives inside the project folder. The agent is told to write it there too. */
    public String path() {
        return ".chycode/specs/" + id() + ".md";
    }

    public static SpecKind parse(String value) {
        for (SpecKind kind : values()) {
            if (kind.id().equalsIgnoreCase(value == null ? "" : value.strip())) return kind;
        }
        throw new IllegalArgumentException("Unknown spec kind: " + value + " (use requirements, design or tasks)");
    }
}
