package t13.task.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

public class ConversationManager {

    private static final String CONVERSATION_PREFIX = "conversation:";
    private static final String CONVERSATION_LIST_KEY = "conversations:list";

    private final UmsAgent umsAgent;
    private final StringRedisTemplate redis;
    private final String systemPrompt;
    private final ObjectMapper mapper = new ObjectMapper();

    public ConversationManager(UmsAgent umsAgent, StringRedisTemplate redis, String systemPrompt) {
        this.umsAgent = umsAgent;
        this.redis = redis;
        this.systemPrompt = systemPrompt;
    }

    public Map<String, Object> createConversation(String title) {
        //TODO:
        // - Generate a random UUID id and capture Instant.now() as a timestamp string
        // - Build a LinkedHashMap: id, title (default to "New Conversation" if blank/null),
        //   messages=new ArrayList<>(), created_at, updated_at
        // - Persist to Redis: opsForValue().set(CONVERSATION_PREFIX + id, toJson(conversation))
        // - Add id to sorted set: opsForZSet().add(CONVERSATION_LIST_KEY, id, epochMillis)
        // - Return the conversation Map
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        String timestamp = now.toString();
        Map<String, Object> conversation = new LinkedHashMap<>();
        conversation.put("id", id);
        conversation.put("title", title == null || title.isBlank() ? "New Conversation" : title);
        conversation.put("messages", new ArrayList<>());
        conversation.put("created_at", timestamp);
        conversation.put("updated_at", timestamp);
        redis.opsForValue().set(CONVERSATION_PREFIX + id, toJson(conversation));
        redis.opsForZSet().add(CONVERSATION_LIST_KEY, id, now.toEpochMilli());
        return conversation;
    }

    public List<Map<String, Object>> listConversations() {
        //TODO:
        // - Fetch all ids from CONVERSATION_LIST_KEY via redis.opsForZSet().reverseRange(0, -1)
        // - If null, return empty list
        // - For each id, load JSON from Redis and parse it; skip if null
        // - Build a summary LinkedHashMap per conversation: id, title, created_at, updated_at,
        //   message_count (size of the "messages" list)
        // - Return the list of summaries
        Set<String> ids = redis.opsForZSet().reverseRange(CONVERSATION_LIST_KEY, 0, -1);
        if (ids == null) {
            return new ArrayList<>();
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (String id : ids) {
            String json = redis.opsForValue().get(CONVERSATION_PREFIX + id);
            if (json == null) {
                continue;
            }
            Map<String, Object> conversation = fromJson(json);
            List<?> messages = (List<?>) conversation.get("messages");
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("id", conversation.get("id"));
            summary.put("title", conversation.get("title"));
            summary.put("created_at", conversation.get("created_at"));
            summary.put("updated_at", conversation.get("updated_at"));
            summary.put("message_count", messages == null ? 0 : messages.size());
            result.add(summary);
        }
        return result;
    }

    public Map<String, Object> getConversation(String id) {
        //TODO:
        // - Load JSON from Redis for CONVERSATION_PREFIX + id
        // - If null, return null; otherwise parse and return via fromJson()
        String json = redis.opsForValue().get(CONVERSATION_PREFIX + id);
        return json == null ? null : fromJson(json);
    }

    public boolean deleteConversation(String id) {
        //TODO:
        // - Delete key CONVERSATION_PREFIX + id from Redis
        // - If deleted (non-null true), remove id from CONVERSATION_LIST_KEY sorted set and return true
        // - Otherwise return false
        Boolean deleted = redis.delete(CONVERSATION_PREFIX + id);
        if (Boolean.TRUE.equals(deleted)) {
            redis.opsForZSet().remove(CONVERSATION_LIST_KEY, id);
            return true;
        }
        return false;
    }

    public Map<String, Object> chat(String conversationId, Message userMessage) {
        //TODO:
        // - Load messages via loadMessages(conversationId)
        // - If messages is empty, add a system Message with systemPrompt (null toolCallId, null toolCalls)
        // - Add userMessage to messages
        // - Call umsAgent.response(messages) to get aiMessage
        // - Persist updated messages via saveMessages(conversationId, messages)
        // - Return a Map with "content" (aiMessage content or "") and "conversation_id"
        List<Message> messages = loadMessages(conversationId);
        if (messages.isEmpty()) {
            messages.add(new Message("system", systemPrompt, null, null));
        }
        messages.add(userMessage);
        Message aiMessage = umsAgent.response(messages);
        saveMessages(conversationId, messages);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("content", aiMessage.getContent() != null ? aiMessage.getContent() : "");
        result.put("conversation_id", conversationId);
        return result;
    }

    public void streamChat(String conversationId, Message userMessage, OutputStream out) throws IOException {
        //TODO:
        // - Write a SSE event containing {"conversation_id": conversationId} via writeSse()
        // - Load messages via loadMessages(); if empty, add system prompt Message; add userMessage
        // - Call umsAgent.streamResponse(messages, out)
        // - Persist updated messages via saveMessages(conversationId, messages)
        writeSse(out, toJson(Map.of("conversation_id", conversationId)));
        List<Message> messages = loadMessages(conversationId);
        if (messages.isEmpty()) {
            messages.add(new Message("system", systemPrompt, null, null));
        }
        messages.add(userMessage);
        umsAgent.streamResponse(messages, out);
        saveMessages(conversationId, messages);
    }

    @SuppressWarnings("unchecked")
    private List<Message> loadMessages(String conversationId) {
        //TODO:
        // - Call getConversation(conversationId); if null, throw NoSuchElementException
        // - Extract "messages" as List<Map<String, Object>> from the conversation map
        // - If null, return an empty ArrayList
        // - Map each entry to a Message via mapper.convertValue() and collect into a mutable ArrayList
        Map<String, Object> conversation = getConversation(conversationId);
        if (conversation == null) {
            throw new NoSuchElementException("Conversation not found: " + conversationId);
        }
        List<Map<String, Object>> raw = (List<Map<String, Object>>) conversation.get("messages");
        if (raw == null) {
            return new ArrayList<>();
        }
        return raw.stream()
                .map(m -> mapper.convertValue(m, Message.class))
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private void saveMessages(String conversationId, List<Message> messages) {
        //TODO:
        // - Load existing JSON from Redis for CONVERSATION_PREFIX + conversationId; if null, return
        // - Parse the JSON via fromJson(), replace "messages" with Message::toDict list, update "updated_at"
        // - Save back to Redis via opsForValue().set() and refresh the sorted set score
        String json = redis.opsForValue().get(CONVERSATION_PREFIX + conversationId);
        if (json == null) {
            return;
        }
        Map<String, Object> conversation = fromJson(json);
        Instant now = Instant.now();
        conversation.put("messages", messages.stream().map(Message::toDict).collect(Collectors.toList()));
        conversation.put("updated_at", now.toString());
        redis.opsForValue().set(CONVERSATION_PREFIX + conversationId, toJson(conversation));
        redis.opsForZSet().add(CONVERSATION_LIST_KEY, conversationId, now.toEpochMilli());
    }

    private void writeSse(OutputStream out, String data) throws IOException {
        //TODO:
        // - Write "data: " + data + "\n\n" as UTF-8 bytes to out, then flush
        out.write(("data: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private String toJson(Object obj) {
        //TODO:
        // - Serialize obj to JSON string via mapper.writeValueAsString(); wrap any exception in RuntimeException
        try {
            return mapper.writeValueAsString(obj);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> fromJson(String json) {
        //TODO:
        // - Parse JSON string to LinkedHashMap via mapper.readValue(); wrap any exception in RuntimeException
        try {
            return mapper.readValue(json, LinkedHashMap.class);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
