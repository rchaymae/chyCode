package com.chycode.workspace;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record FileNode(String name, String path, String type, List<FileNode> children) {

    public static FileNode file(String name, String path) {
        return new FileNode(name, path, "file", null);
    }

    public static FileNode dir(String name, String path, List<FileNode> children) {
        return new FileNode(name, path, "dir", children);
    }
}
