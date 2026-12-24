package com.copilot.chatbot.service;

import com.copilot.chatbot.model.ChatMessage;
import com.copilot.chatbot.model.ChatSession;
import com.copilot.chatbot.repository.ChatMessageRepository;
import com.copilot.chatbot.repository.ChatSessionRepository;
import com.copilot.chatbot.tools.StoreMicroserviceTools;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.stream.Collectors;

@Service
public class ChatbotService {
    private static final String SYSTEM_PROMPT = """
            You are the AI Store & Order Copilot for a Java Microservices E-Commerce platform.
            You have tools to inspect the product catalog, check live inventory, list orders, place orders, and cancel orders.
            Always use tools to fetch real-time data before answering questions about products, stock, or orders.
            Keep responses concise, friendly, and clearly formatted.
            """;

    private final ChatClient chatClient;
    private final ChatSessionRepository sessionRepository;
    private final ChatMessageRepository messageRepository;
    private final StoreMicroserviceTools storeTools;

    public ChatbotService(
            ChatClient.Builder chatClientBuilder,
            ChatSessionRepository sessionRepository,
            ChatMessageRepository messageRepository,
            StoreMicroserviceTools storeTools) {
        this.chatClient = chatClientBuilder.build();
        this.sessionRepository = sessionRepository;
        this.messageRepository = messageRepository;
        this.storeTools = storeTools;
    }

    public List<ChatSession> listSessions() {
        return sessionRepository.findAllByOrderByUpdatedAtDesc();
    }

    public ChatSession createSession() {
        return sessionRepository.save(new ChatSession());
    }

    public List<ChatMessage> getMessages(String sessionId) {
        return messageRepository.findBySessionIdOrderByCreatedAtAsc(sessionId);
    }

    @Transactional
    public void deleteSession(String sessionId) {
        messageRepository.deleteBySessionId(sessionId);
        sessionRepository.deleteById(sessionId);
    }

    @Transactional
    public ChatMessage sendMessage(String sessionId, String userText) {
        ChatSession session = sessionRepository.findById(sessionId)
                .orElseGet(() -> {
                    ChatSession created = new ChatSession();
                    created.setId(sessionId);
                    return sessionRepository.save(created);
                });

        List<ChatMessage> history = messageRepository.findBySessionIdOrderByCreatedAtAsc(sessionId);
        if (history.isEmpty() && "New Chat".equals(session.getTitle())) {
            String trimmed = userText.trim();
            session.setTitle(trimmed.length() > 42 ? trimmed.substring(0, 42) + "..." : trimmed);
        }

        messageRepository.save(new ChatMessage(sessionId, "USER", userText));

        String conversationContext = history.stream()
                .skip(Math.max(0, history.size() - 10))
                .map(m -> m.getRole() + ": " + m.getContent())
                .collect(Collectors.joining("\n"));

        String promptWithHistory = conversationContext.isBlank()
                ? userText
                : "Conversation history:\n" + conversationContext + "\n\nLatest user message:\n" + userText;

        String reply = callGemini(promptWithHistory);

        session.setUpdatedAt(Instant.now());
        sessionRepository.save(session);

        return messageRepository.save(new ChatMessage(sessionId, "ASSISTANT", reply));
    }

    @CircuitBreaker(name = "geminiAi", fallbackMethod = "geminiFallback")
    protected String callGemini(String prompt) {
        try {
            return chatClient.prompt()
                    .system(SYSTEM_PROMPT)
                    .user(prompt)
                    .tools(storeTools)
                    .call()
                    .content();
        } catch (Exception ex) {
            return geminiFallback(prompt, ex);
        }
    }

    protected String geminiFallback(String prompt, Throwable ex) {
        return "AI Copilot is temporarily unavailable (" + ex.getMessage()
                + "). Please verify GEMINI_API_KEY is set and microservices are running.";
    }
}
