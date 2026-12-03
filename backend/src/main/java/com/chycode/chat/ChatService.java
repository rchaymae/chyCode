package com.chycode.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps the agent's conversation memory in the database, so a project's chat survives a restart.
 * Spring AI's {@code MessageWindowChatMemory} uses this as its store (see AiConfig). Tool calls and
 * tool results are not kept: only what the user said and what the agent answered.
 */
@Service
public class ChatService implements ChatMemoryRepository {

    private final ChatMessageRepository messages;

    public ChatService(ChatMessageRepository messages) {
        this.messages = messages;
    }

    public record HistoryEntry(String role, String text) {
    }

    /** The conversation as the user saw it, oldest first. */
    @Transactional(readOnly = true)
    public List<HistoryEntry> history(String projectId) {
        return messages.findByConversationIdOrderByIdAsc(projectId).stream()
                .filter(m -> !m.getRole().equals("system"))
                .map(m -> new HistoryEntry(m.getRole(), m.getContent()))
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<String> findConversationIds() {
        return messages.findConversationIds();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Message> findByConversationId(String conversationId) {
        List<Message> result = new ArrayList<>();
        for (ChatMessage m : messages.findByConversationIdOrderByIdAsc(conversationId)) {
            switch (m.getRole()) {
                case "user" -> result.add(new UserMessage(m.getContent()));
                case "assistant" -> result.add(new AssistantMessage(m.getContent()));
                case "system" -> result.add(new SystemMessage(m.getContent()));
                default -> { }
            }
        }
        return result;
    }

    /** Replaces the stored conversation with {@code window}, the messages the memory keeps. */
    @Override
    @Transactional
    public void saveAll(String conversationId, List<Message> window) {
        messages.deleteByConversationId(conversationId);
        List<ChatMessage> rows = new ArrayList<>();
        for (Message message : window) {
            if (message.getMessageType() == MessageType.TOOL) continue;
            String text = message.getText();
            if (text == null || text.isBlank()) continue; // an assistant turn that only called tools
            rows.add(new ChatMessage(conversationId, message.getMessageType().name().toLowerCase(Locale.ROOT), text));
        }
        messages.saveAll(rows);
    }

    @Override
    @Transactional
    public void deleteByConversationId(String conversationId) {
        messages.deleteByConversationId(conversationId);
    }
}
