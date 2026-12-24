package com.copilot.chatbot.controller;

import com.copilot.chatbot.model.ChatMessage;
import com.copilot.chatbot.model.ChatSession;
import com.copilot.chatbot.service.ChatbotService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/chat")
public class ChatbotController {
    private final ChatbotService chatbotService;

    public ChatbotController(ChatbotService chatbotService) {
        this.chatbotService = chatbotService;
    }

    public record ChatRequest(String message) {}

    @GetMapping("/sessions")
    public List<ChatSession> listSessions() {
        return chatbotService.listSessions();
    }

    @PostMapping("/sessions")
    public ChatSession createSession() {
        return chatbotService.createSession();
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public List<ChatMessage> getMessages(@PathVariable String sessionId) {
        return chatbotService.getMessages(sessionId);
    }

    @DeleteMapping("/sessions/{sessionId}")
    public ResponseEntity<Void> deleteSession(@PathVariable String sessionId) {
        chatbotService.deleteSession(sessionId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/sessions/{sessionId}/messages")
    public ChatMessage sendMessage(@PathVariable String sessionId, @RequestBody ChatRequest request) {
        return chatbotService.sendMessage(sessionId, request.message());
    }
}
