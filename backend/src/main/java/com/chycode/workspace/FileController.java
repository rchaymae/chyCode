package com.chycode.workspace;

import java.io.IOException;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** File endpoints the editor uses. Accepting a proposed change in the UI saves it through PUT. */
@RestController
@RequestMapping("/api/projects/{projectId}/files")
public class FileController {

    private final FileService files;

    public FileController(FileService files) {
        this.files = files;
    }

    public record FileContent(String content) {
    }

    @GetMapping("/tree")
    public List<FileNode> tree(@PathVariable String projectId) throws IOException {
        return files.tree(projectId);
    }

    @GetMapping
    public FileContent read(@PathVariable String projectId, @RequestParam String path) throws IOException {
        return new FileContent(files.read(projectId, path));
    }

    @PutMapping
    public void write(@PathVariable String projectId, @RequestParam String path,
                      @RequestBody FileContent body) throws IOException {
        files.write(projectId, path, body.content());
    }
}
