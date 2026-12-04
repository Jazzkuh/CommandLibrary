package com.jazzkuh.commandlib.common;

import lombok.Getter;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

public record AnnotationSubCommand(@Getter String name, @Getter String usage, @Getter List<String> aliases,
                                   @Getter List<String> hiddenAliases, @Getter String description,
                                   @Getter String permission, @Getter Method method) {
    public AnnotationSubCommand(String name, String usage, List<String> aliases, String description, String permission, Method method) {
        this(name, usage, aliases, List.of(), description, permission, method);
    }

    public List<String> labels() {
        List<String> labels = new ArrayList<>(this.visibleLabels());
        labels.addAll(this.hiddenAliases);
        return labels;
    }

    public List<String> visibleLabels() {
        List<String> labels = new ArrayList<>(List.of(this.name));
        labels.addAll(this.aliases);
        return labels;
    }
}
