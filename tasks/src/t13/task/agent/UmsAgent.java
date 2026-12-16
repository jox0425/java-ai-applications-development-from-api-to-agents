package t13.task.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.openai.client.OpenAIClient;
import com.openai.client.okhttp.OpenAIOkHttpClient;
import com.openai.core.JsonValue;
import com.openai.helpers.ChatCompletionAccumulator;
import com.openai.models.FunctionDefinition;
import com.openai.models.FunctionParameters;
import com.openai.models.chat.completions.*;
import t13.task.agent.tools.BaseTool;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.stream.Collectors;

public class UmsAgent {

    private OpenAIClient openAIClient;
    private final ObjectMapper mapper = new ObjectMapper();
    private String model;
    private Map<String, BaseTool> tools;
    private List<ChatCompletionTool> toolSchemas;
    private Guardrail guardrail;

    public UmsAgent(String apiKey, String model, List<BaseTool> tools, Guardrail guardrail) {
        //TODO:
        // - Assign model and guardrail fields
        // - Build this.tools as Map<String, BaseTool> via Collectors.toMap(BaseTool::getName, ...)
        // - Build this.toolSchemas by streaming tools, mapping each getSchema() through convertTool()
        // - Initialize openAIClient via OpenAIOkHttpClient.builder().apiKey(apiKey).build()
        this.model = model;
        this.guardrail = guardrail;
        this.tools = tools.stream().collect(Collectors.toMap(BaseTool::getName, t -> t));
        this.toolSchemas = tools.stream().map(t -> convertTool(t.getSchema())).toList();
        this.openAIClient = OpenAIOkHttpClient.builder().apiKey(apiKey).build();
    }

    public Message response(List<Message> messages) {
        //TODO:
        // - Build ChatCompletionCreateParams with model, toolSchemas, and toSdkMessages(messages)
        // - Call openAIClient.chat().completions().create() and extract the first choice message
        // - Extract toolCalls from the response; wrap the result into a Message via fromSdkMessage()
        // - If toolCalls non-empty: add aiMessage to messages, call callTools(), recurse with response()
        // - Otherwise return aiMessage
        ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .model(model)
                .tools(toolSchemas)
                .messages(toSdkMessages(messages))
                .build();
        ChatCompletionMessage sdkMessage = openAIClient.chat().completions().create(params)
                .choices().getFirst().message();
        List<ChatCompletionMessageToolCall> toolCalls = sdkMessage.toolCalls().orElse(List.of());
        Message aiMessage = fromSdkMessage(sdkMessage, toolCalls);
        if (!toolCalls.isEmpty()) {
            messages.add(aiMessage);
            callTools(toolCalls, messages);
            return response(messages);
        }
        return aiMessage;
    }

    public void streamResponse(List<Message> messages, OutputStream out) throws IOException {
        //TODO:
        // - Build ChatCompletionCreateParams with model, toolSchemas, and toSdkMessages(messages)
        // - Create a ChatCompletionAccumulator
        // - Open a streaming session via openAIClient.chat().completions().createStreaming()
        // - For each chunk: call accumulator.accumulate(); if delta.content is non-empty,
        //   serialize as SSE JSON {"choices":[{"delta":{"content":"..."},"index":0,"finish_reason":null}]}
        //   and write via writeSse()
        // - After the stream closes, extract the accumulated message and its toolCalls
        // - If toolCalls non-empty:
        //   a. Convert to Message via fromSdkMessage() and add to messages
        //   b. Write a "tool_activity" call-event SSE for each toolCall (type, name, arguments)
        //   c. Record messages.size() as prevLen; call callTools(); slice the new tool-result messages
        //   d. Write a "tool_activity" result-event SSE for each result (type, name, content)
        //   e. Recurse via streamResponse() and return
        // - If no toolCalls: add final assistant Message; write empty-delta SSE then "[DONE]" via writeSse()
        ChatCompletionCreateParams params = ChatCompletionCreateParams.builder()
                .model(model)
                .tools(toolSchemas)
                .messages(toSdkMessages(messages))
                .build();
        ChatCompletionAccumulator accumulator = ChatCompletionAccumulator.create();

        try (var stream = openAIClient.chat().completions().createStreaming(params)) {
            for (ChatCompletionChunk chunk : (Iterable<ChatCompletionChunk>) stream.stream()::iterator) {
                accumulator.accumulate(chunk);
                if (chunk.choices().isEmpty()) {
                    continue;
                }
                String content = chunk.choices().getFirst().delta().content().orElse("");
                if (!content.isEmpty()) {
                    writeSse(out, mapper.writeValueAsString(sseChunk(content)));
                }
            }
        }

        ChatCompletionMessage sdkMessage = accumulator.chatCompletion().choices().getFirst().message();
        List<ChatCompletionMessageToolCall> toolCalls = sdkMessage.toolCalls().orElse(List.of());
        Message aiMessage = fromSdkMessage(sdkMessage, toolCalls);

        if (!toolCalls.isEmpty()) {
            messages.add(aiMessage);
            for (ChatCompletionMessageToolCall toolCall : toolCalls) {
                writeSse(out, mapper.writeValueAsString(Map.of("tool_activity", Map.of(
                        "type", "call",
                        "name", toolCall.function().name(),
                        "arguments", parseArguments(toolCall.function().arguments())
                ))));
            }
            int prevLen = messages.size();
            callTools(toolCalls, messages);
            List<Message> results = new ArrayList<>(messages.subList(prevLen, messages.size()));
            for (int i = 0; i < results.size(); i++) {
                String name = i < toolCalls.size() ? toolCalls.get(i).function().name() : "";
                writeSse(out, mapper.writeValueAsString(Map.of("tool_activity", Map.of(
                        "type", "result",
                        "name", name,
                        "content", results.get(i).getContent() != null ? results.get(i).getContent() : ""
                ))));
            }
            streamResponse(messages, out);
            return;
        }

        messages.add(aiMessage);
        writeSse(out, mapper.writeValueAsString(sseChunk(null)));
        writeSse(out, "[DONE]");
    }

    @SuppressWarnings("unchecked")
    private void callTools(List<ChatCompletionMessageToolCall> toolCalls, List<Message> messages) {
        //TODO:
        // - For each toolCall: extract toolCallId, toolName, and argumentsJson
        // - Look up the BaseTool by toolName in this.tools
        // - Parse argumentsJson into Map<String, Object> via mapper.readValue()
        // - Execute tool.execute(toolCallId, arguments); apply guardrail.redact() on result content
        // - Add the result Message to messages
        // - If tool not found, add an error Message (role="tool", toolCallId set, content = error text)
        for (ChatCompletionMessageToolCall toolCall : toolCalls) {
            String toolCallId = toolCall.id();
            String toolName = toolCall.function().name();
            String argumentsJson = toolCall.function().arguments();
            BaseTool tool = this.tools.get(toolName);
            if (tool == null) {
                messages.add(new Message("tool", "ERROR: Unknown tool '" + toolName + "'", toolCallId, null));
                continue;
            }
            Message result;
            try {
                Map<String, Object> arguments = mapper.readValue(argumentsJson, Map.class);
                result = tool.execute(toolCallId, arguments);
            } catch (Exception e) {
                result = new Message("tool", "ERROR during tool call execution:\n " + e, toolCallId, null);
            }
            result.setContent(guardrail.redact(result.getContent()));
            messages.add(result);
        }
    }

    private List<ChatCompletionMessageParam> toSdkMessages(List<Message> messages) {
        //TODO:
        // - Map each Message to a ChatCompletionMessageParam via toSdkMessage()
        return messages.stream().map(this::toSdkMessage).toList();
    }

    @SuppressWarnings("unchecked")
    private ChatCompletionMessageParam toSdkMessage(Message msg) {
        //TODO:
        // - Switch on msg.getRole():
        //   - "system"    → ChatCompletionMessageParam.ofSystem() with ChatCompletionSystemMessageParam
        //   - "user"      → ChatCompletionMessageParam.ofUser() with ChatCompletionUserMessageParam
        //   - "assistant" → ChatCompletionAssistantMessageParam.builder(); if toolCalls present, map each
        //                   to ChatCompletionMessageToolCall with id, type=JsonValue.from("function"),
        //                   and function(name + arguments); then yield ofAssistant()
        //   - "tool"      → ChatCompletionMessageParam.ofTool() with toolCallId and content
        //   - default     → throw IllegalArgumentException
        return switch (msg.getRole()) {
            case "system" -> ChatCompletionMessageParam.ofSystem(
                    ChatCompletionSystemMessageParam.builder().content(msg.getContent()).build());
            case "user" -> ChatCompletionMessageParam.ofUser(
                    ChatCompletionUserMessageParam.builder().content(msg.getContent()).build());
            case "assistant" -> {
                var builder = ChatCompletionAssistantMessageParam.builder();
                if (msg.getContent() != null) {
                    builder.content(msg.getContent());
                }
                if (msg.getToolCalls() != null && !msg.getToolCalls().isEmpty()) {
                    List<ChatCompletionMessageToolCall> calls = new ArrayList<>();
                    for (Map<String, Object> tc : msg.getToolCalls()) {
                        Map<String, Object> fn = (Map<String, Object>) tc.get("function");
                        calls.add(ChatCompletionMessageToolCall.builder()
                                .id((String) tc.get("id"))
                                .type(JsonValue.from("function"))
                                .function(ChatCompletionMessageToolCall.Function.builder()
                                        .name((String) fn.get("name"))
                                        .arguments((String) fn.get("arguments"))
                                        .build())
                                .build());
                    }
                    builder.toolCalls(calls);
                }
                yield ChatCompletionMessageParam.ofAssistant(builder.build());
            }
            case "tool" -> ChatCompletionMessageParam.ofTool(
                    ChatCompletionToolMessageParam.builder()
                            .toolCallId(msg.getToolCallId())
                            .content(msg.getContent() != null ? msg.getContent() : "")
                            .build());
            default -> throw new IllegalArgumentException("Unknown role: " + msg.getRole());
        };
    }

    private Message fromSdkMessage(ChatCompletionMessage msg, List<ChatCompletionMessageToolCall> toolCalls) {
        //TODO:
        // - Extract content via msg.content().orElse(null)
        // - If toolCalls non-empty, map each to a Map with "id", "type"="function",
        //   and "function" containing "name" and "arguments"
        // - Return new Message("assistant", content, null, toolCallMaps or null if empty)
        String content = msg.content().orElse(null);
        List<Map<String, Object>> toolCallMaps = toolCalls.stream()
                .map(tc -> {
                    Map<String, Object> call = new LinkedHashMap<>();
                    call.put("id", tc.id());
                    call.put("type", "function");
                    call.put("function", Map.of(
                            "name", tc.function().name(),
                            "arguments", tc.function().arguments()));
                    return call;
                })
                .collect(Collectors.toList());
        return new Message("assistant", content, null, toolCallMaps.isEmpty() ? null : toolCallMaps);
    }

    @SuppressWarnings("unchecked")
    private ChatCompletionTool convertTool(Map<String, Object> toolMap) {
        //TODO:
        // - Extract "function" map, then name, description, and parameters from it
        // - Build FunctionParameters via FunctionParameters.builder(), adding each parameter entry
        //   via putAdditionalProperty(k, JsonValue.from(v))
        // - Return a ChatCompletionTool with type=JsonValue.from("function"), name, description, parameters
        Map<String, Object> function = (Map<String, Object>) toolMap.get("function");
        String name = (String) function.get("name");
        String description = (String) function.getOrDefault("description", "");
        Map<String, Object> parameters = (Map<String, Object>) function.get("parameters");
        var paramsBuilder = FunctionParameters.builder();
        if (parameters != null) {
            parameters.forEach((k, v) -> paramsBuilder.putAdditionalProperty(k, JsonValue.from(v)));
        }
        return ChatCompletionTool.builder()
                .type(JsonValue.from("function"))
                .function(FunctionDefinition.builder()
                        .name(name)
                        .description(description)
                        .parameters(paramsBuilder.build())
                        .build())
                .build();
    }

    private void writeSse(OutputStream out, String data) throws IOException {
        //TODO:
        // - Write "data: " + data + "\n\n" as UTF-8 bytes to out, then flush
        out.write(("data: " + data + "\n\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private Map<String, Object> sseChunk(String content) {
        Map<String, Object> delta = new LinkedHashMap<>();
        if (content != null) {
            delta.put("content", content);
        }
        Map<String, Object> choice = new LinkedHashMap<>();
        choice.put("delta", delta);
        choice.put("index", 0);
        choice.put("finish_reason", null);
        return Map.of("choices", List.of(choice));
    }

    private Object parseArguments(String argumentsJson) {
        try {
            return mapper.readValue(argumentsJson, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }
}
