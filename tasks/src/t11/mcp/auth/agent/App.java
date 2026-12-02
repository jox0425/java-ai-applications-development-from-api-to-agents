package t11.mcp.auth.agent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Scanner;

import com.openai.models.chat.completions.ChatCompletionMessageParam;
import com.openai.models.chat.completions.ChatCompletionUserMessageParam;
import commons.Constants;
import t11.mcp.auth.agent.clients.ApiKeyMcpClient;
import t11.mcp.auth.agent.clients.BaseMcpClient;

public class App {

    private static final String MCP_API_KEY = "dev-secret-key";

    public static void main(String[] args) throws Exception {

        //TODO:
        // - Part 1: uncomment `ApiKeyMcpClient` (port 8007) and comment out the OAuth line
        // - Part 2: uncomment `OAuthMcpClient` (port 8008) and comment out the API key line
        // BaseMcpClient mcpClient = null;
        BaseMcpClient mcpClient = new ApiKeyMcpClient("http://localhost:8007/mcp", MCP_API_KEY);
//        mcpClient = new OAuthMcpClient("http://localhost:8008/mcp");

        try (mcpClient) {

            mcpClient.connect();

            System.out.println("\n=== Available Tools ===");
            List<Map<String, Object>> tools = mcpClient.getTools();
            tools.forEach(t -> {
                Map<?, ?> fn = (Map<?, ?>) t.get("function");
                System.out.println("  " + fn.get("name") + ": " + fn.get("description"));
            });

            List<ChatCompletionMessageParam> messages = new ArrayList<>();

            Agent agent = new Agent(
                Constants.OPENAI_API_KEY,
                Constants.GPT_5_4,
                tools,
                mcpClient
            );

            System.out.println("\nMCP-based Agent is ready! Type your query or 'exit' to exit.");
            Scanner scanner = new Scanner(System.in);

            while (true) {
                System.out.print("\n> ");
                String userInput = scanner.nextLine().strip();

                if ("exit".equalsIgnoreCase(userInput)) {
                    System.out.println("Exiting. Goodbye!");
                    break;
                }

                messages.add(ChatCompletionMessageParam.ofUser(
                    ChatCompletionUserMessageParam.builder().content(userInput).build()
                ));

                ChatCompletionMessageParam aiMessage = agent.getCompletion(messages);
                messages.add(aiMessage);
            }
        }
    }
}
