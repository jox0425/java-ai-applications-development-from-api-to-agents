package t13.task.agent;

import commons.Constants;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.reactive.ReactiveSecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityAutoConfiguration;
import org.springframework.boot.autoconfigure.security.servlet.SecurityFilterAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import t13.task.agent.clients.HttpMcpClient;
import t13.task.agent.clients.StdioMcpClient;
import t13.task.agent.models.McpToolModel;
import t13.task.agent.models.SkillLoader;
import t13.task.agent.models.SkillMetadata;
import t13.task.agent.tools.BaseTool;
import t13.task.agent.tools.McpTool;
import t13.task.agent.tools.ReadSkillTool;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@SpringBootApplication(
        scanBasePackages = "t13.task.agent",
        exclude = {
                SecurityAutoConfiguration.class,
                SecurityFilterAutoConfiguration.class,
                ReactiveSecurityAutoConfiguration.class
        }
)
public class App {

    public static void main(String[] args) {
        //TODO:
        // - Read REDIS_HOST env var (default "localhost") and REDIS_PORT env var (default "6379")
        // - Create a SpringApplication for App.class and set default properties:
        //   server.port=8011, spring.data.redis.host, spring.data.redis.port,
        //   spring.ai.mcp.server.enabled=false, spring.ai.mcp.client.enabled=false
        // - Run the application
        String redisHost = System.getenv().getOrDefault("REDIS_HOST", "localhost");
        String redisPort = System.getenv().getOrDefault("REDIS_PORT", "6379");
        SpringApplication app = new SpringApplication(App.class);
        app.setDefaultProperties(Map.of(
                "server.port", "8011",
                "spring.data.redis.host", redisHost,
                "spring.data.redis.port", redisPort,
                "spring.ai.mcp.server.enabled", "false",
                "spring.ai.mcp.client.enabled", "false"
        ));
        app.run(args);
    }

    @Bean(destroyMethod = "close")
    public HttpMcpClient umsMcpClient() {
        //TODO:
        // - Read UMS_MCP_URL env var (default "http://localhost:8005/mcp")
        // - Create new HttpMcpClient(url), call connect(), and return it
        String url = System.getenv().getOrDefault("UMS_MCP_URL", "http://localhost:8005/mcp");
        HttpMcpClient client = new HttpMcpClient(url);
        client.connect();
        return client;
    }

    @Bean(destroyMethod = "close")
    public StdioMcpClient duckduckgoMcpClient() {
        //TODO:
        // - Create new StdioMcpClient with dockerImage "khshanovskyi/ddg-mcp-server:latest"
        //   (pass null for command, args, and env)
        // - Call connect() and return it
        StdioMcpClient client = new StdioMcpClient("khshanovskyi/ddg-mcp-server:latest", null, null, null);
        client.connect();
        return client;
    }

    @Bean
    public Guardrail guardrail() {
        //TODO:
        // - Return new Guardrail()
        return new Guardrail();
    }

    @Bean
    public UmsAgent umsAgent(HttpMcpClient umsMcpClient, StdioMcpClient duckduckgoMcpClient, Guardrail guardrail) {
        //TODO:
        // - Resolve skillsDir via skillsDir()
        // - Create a tools list; add new ReadSkillTool(skillsDir)
        // - For each McpToolModel from umsMcpClient.getMcpTools(), add new McpTool(umsMcpClient, t)
        // - For each McpToolModel from duckduckgoMcpClient.getMcpTools(), add new McpTool(duckduckgoMcpClient, t)
        // - Return new UmsAgent(Constants.OPENAI_API_KEY, Constants.GPT_5_4, tools, guardrail)
        Path skillsDir = skillsDir();
        List<BaseTool> tools = new ArrayList<>();
        tools.add(new ReadSkillTool(skillsDir));
        for (McpToolModel t : umsMcpClient.getMcpTools()) {
            tools.add(new McpTool(umsMcpClient, t));
        }
        for (McpToolModel t : duckduckgoMcpClient.getMcpTools()) {
            tools.add(new McpTool(duckduckgoMcpClient, t));
        }
        return new UmsAgent(Constants.OPENAI_API_KEY, Constants.GPT_5_4, tools, guardrail);
    }

    @Bean
    public ConversationManager conversationManager(UmsAgent umsAgent, StringRedisTemplate redis) {
        //TODO:
        // - Load skills via SkillLoader.loadSkills(skillsDir())
        // - Build the system prompt via buildSystemPrompt(skills)
        // - Return new ConversationManager(umsAgent, redis, systemPrompt)
        List<SkillMetadata> skills = SkillLoader.loadSkills(skillsDir());
        String systemPrompt = buildSystemPrompt(skills);
        return new ConversationManager(umsAgent, redis, systemPrompt);
    }

    @Bean
    public StringRedisTemplate stringRedisTemplate(RedisConnectionFactory factory) {
        return new StringRedisTemplate(factory);
    }

    @Bean
    public WebMvcConfigurer webMvcConfigurer() {
        return new WebMvcConfigurer() {
            @Override
            public void configureAsyncSupport(AsyncSupportConfigurer configurer) {
                configurer.setDefaultTimeout(-1);
            }
        };
    }

    private static Path skillsDir() {
        //TODO:
        // - Read SKILLS_DIR env var; if non-null, return Path.of(env)
        // - Otherwise return Path.of("tasks/src/t13/task/_skills")
        String env = System.getenv("SKILLS_DIR");
        if (env != null) {
            return Path.of(env);
        }
        return Path.of("tasks/src/t13/task/_skills");
    }

    private static String buildSystemPrompt(List<SkillMetadata> skills) {
        //TODO:
        // - Build an XML <available_skills> block: for each SkillMetadata emit a <skill name="...">
        //   element with <description>, and optionally <license>, <compatibility>,
        //   <metadata> (child elements per entry), and <allowed-tools> (space-joined list)
        // - Wrap the XML block in a system prompt template that instructs the agent to call
        //   read_skill with the skill's SKILL.md path before acting on any skill-related request
        StringBuilder xml = new StringBuilder("<available_skills>\n");
        for (SkillMetadata skill : skills) {
            xml.append("  <skill name=\"").append(skill.name()).append("\">\n");
            xml.append("    <description>").append(skill.description()).append("</description>\n");
            if (skill.license() != null) {
                xml.append("    <license>").append(skill.license()).append("</license>\n");
            }
            if (skill.compatibility() != null) {
                xml.append("    <compatibility>").append(skill.compatibility()).append("</compatibility>\n");
            }
            if (skill.metadata() != null && !skill.metadata().isEmpty()) {
                xml.append("    <metadata>\n");
                skill.metadata().forEach((k, v) ->
                        xml.append("      <").append(k).append(">").append(v).append("</").append(k).append(">\n"));
                xml.append("    </metadata>\n");
            }
            if (skill.allowedTools() != null && !skill.allowedTools().isEmpty()) {
                xml.append("    <allowed-tools>").append(String.join(" ", skill.allowedTools())).append("</allowed-tools>\n");
            }
            xml.append("  </skill>\n");
        }
        xml.append("</available_skills>");

        return """
                You are the Users Management Agent. You help operators manage users and search the web through the tools you have.

                You have access to skills. Before acting on any request related to a skill, call the `read_skill` tool \
                with the path to that skill's SKILL.md (relative to the skills root, e.g. /ums-user-management/SKILL.md) \
                and follow its instructions exactly.

                %s
                """.formatted(xml);
    }
}
