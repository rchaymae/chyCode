package com.chycode.chat;

import com.chycode.chat.ChatService.HistoryEntry;
import java.util.List;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Reads or clears what the agent remembers of a project's conversation. */
@RestController
@RequestMapping("/api/projects/{projectId}/chat/history")
public class ChatHistoryController {

    private final ChatService chat;
    private final ChatMemory memory;

    public ChatHistoryController(ChatService chat, ChatMemory memory) {
        this.chat = chat;
        this.memory = memory;
    }

    @GetMapping
    public List<HistoryEntry> history(@PathVariable String projectId) {
        return chat.history(projectId);
    }

    /** Starts a fresh conversation: the agent forgets earlier messages. */
    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@PathVariable String projectId) {
        memory.clear(projectId);
    }
}
