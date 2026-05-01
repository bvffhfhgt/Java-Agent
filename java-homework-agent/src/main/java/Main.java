import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Scanner;

public class Main {

    public static void main(String[] args) throws Exception {
        System.out.println("请输入 Java 编程题题目，输入单独一行 END 结束：");

        Scanner scanner = new Scanner(System.in);
        StringBuilder problemBuilder = new StringBuilder();

        while (scanner.hasNextLine()) {
            String line = scanner.nextLine();
            if ("END".equalsIgnoreCase(line.trim())) {
                break;
            }
            problemBuilder.append(line).append("\n");
        }

        String problem = problemBuilder.toString().trim();

        if (problem.isEmpty()) {
            System.out.println("题目不能为空。");
            return;
        }

        LLMClient client = createClient();

        JavaHomeworkAgent agent = new JavaHomeworkAgent(client);
        TaskContext result = agent.run(problem);

        ConsolePrinter.print(result);

        Path outputDir = Path.of("agent-output");
        Files.createDirectories(outputDir);

        Files.writeString(outputDir.resolve("Solution.java"), result.generatedCode, StandardCharsets.UTF_8);
        Files.writeString(outputDir.resolve("analysis.md"), result.toMarkdown(), StandardCharsets.UTF_8);

        System.out.println("\n已生成文件：");
        System.out.println("agent-output/Solution.java");
        System.out.println("agent-output/analysis.md");
    }

    private static LLMClient createClient() {
        String apiKey = System.getenv("LLM_API_KEY");
        String baseUrl = System.getenv("LLM_BASE_URL");
        String model = System.getenv("LLM_MODEL");

        if (notBlank(apiKey) && notBlank(baseUrl) && notBlank(model)) {
            return new HttpLLMClient(apiKey, baseUrl, model);
        }

        return new LocalTemplateLLMClient();
    }

    private static boolean notBlank(String value) {
        return value != null && !value.trim().isEmpty();
    }
}

class JavaHomeworkAgent {

    private final LLMClient llmClient;
    private final TokenTracker tokenTracker = new TokenTracker();

    public JavaHomeworkAgent(LLMClient llmClient) {
        this.llmClient = llmClient;
    }

    public TaskContext run(String problem) throws Exception {
        TaskContext context = new TaskContext();
        context.originalProblem = problem;

        Agent parser = new ProblemParserAgent(llmClient, tokenTracker);
        Agent planner = new SolutionPlannerAgent(llmClient, tokenTracker);
        Agent coder = new CodeGeneratorAgent(llmClient, tokenTracker);
        Agent tester = new TestCaseAgent(llmClient, tokenTracker);
        Agent reviewer = new CodeReviewAgent(llmClient, tokenTracker);

        context.parsedRequirement = parser.run(context);
        context.solutionPlan = planner.run(context);
        context.generatedCode = CodeBlockCleaner.clean(coder.run(context));
        context.testCases = tester.run(context);
        context.reviewResult = reviewer.run(context);
        context.tokenReport = tokenTracker.report();

        return context;
    }
}

class TaskContext {
    String originalProblem;
    String parsedRequirement;
    String solutionPlan;
    String generatedCode;
    String testCases;
    String reviewResult;
    String tokenReport;

    public String toMarkdown() {
        return "# Java 作业辅助 Agent 分析报告\n\n"
                + "生成时间：" + LocalDateTime.now() + "\n\n"
                + "## 1. 原始题目\n\n"
                + originalProblem + "\n\n"
                + "## 2. 题目解析\n\n"
                + parsedRequirement + "\n\n"
                + "## 3. 解题思路\n\n"
                + solutionPlan + "\n\n"
                + "## 4. 生成代码\n\n"
                + "```java\n"
                + generatedCode + "\n"
                + "```\n\n"
                + "## 5. 测试用例\n\n"
                + testCases + "\n\n"
                + "## 6. 代码审查\n\n"
                + reviewResult + "\n\n"
                + "## 7. Token Plan 估算\n\n"
                + tokenReport + "\n";
    }
}

interface Agent {
    String run(TaskContext context) throws Exception;
}

abstract class BaseAgent implements Agent {

    protected final LLMClient llmClient;
    protected final TokenTracker tokenTracker;

    public BaseAgent(LLMClient llmClient, TokenTracker tokenTracker) {
        this.llmClient = llmClient;
        this.tokenTracker = tokenTracker;
    }

    protected String ask(String systemPrompt, String userPrompt) throws Exception {
        String output = llmClient.chat(systemPrompt, userPrompt);
        tokenTracker.add(systemPrompt + "\n" + userPrompt, output);
        return output;
    }
}

class ProblemParserAgent extends BaseAgent {

    public ProblemParserAgent(LLMClient llmClient, TokenTracker tokenTracker) {
        super(llmClient, tokenTracker);
    }

    @Override
    public String run(TaskContext context) throws Exception {
        String systemPrompt = """
                你是 Java 编程题题目解析 Agent。
                你的任务是把用户给出的编程题拆解清楚。
                请输出以下内容：
                1. 问题目标
                2. 输入格式
                3. 输出格式
                4. 数据范围和约束
                5. 边界情况
                6. 容易出错的地方

                不要直接写代码。
                """;

        String userPrompt = """
                请解析下面这道 Java 编程题：

                %s
                """.formatted(context.originalProblem);

        return ask(systemPrompt, userPrompt);
    }
}

class SolutionPlannerAgent extends BaseAgent {

    public SolutionPlannerAgent(LLMClient llmClient, TokenTracker tokenTracker) {
        super(llmClient, tokenTracker);
    }

    @Override
    public String run(TaskContext context) throws Exception {
        String systemPrompt = """
                你是 Java 编程题解题规划 Agent。
                你的任务是根据题目解析结果设计解题方案。
                请输出：
                1. 核心算法思想
                2. 关键步骤
                3. 时间复杂度
                4. 空间复杂度
                5. Java 实现时需要注意的点

                不要直接写完整代码。
                """;

        String userPrompt = """
                原始题目：

                %s

                题目解析：

                %s

                请给出解题规划。
                """.formatted(context.originalProblem, context.parsedRequirement);

        return ask(systemPrompt, userPrompt);
    }
}

class CodeGeneratorAgent extends BaseAgent {

    public CodeGeneratorAgent(LLMClient llmClient, TokenTracker tokenTracker) {
        super(llmClient, tokenTracker);
    }

    @Override
    public String run(TaskContext context) throws Exception {
        String systemPrompt = """
                你是 Java 代码生成 Agent。
                你需要根据题目、题目解析和解题思路生成完整 Java 代码。

                代码要求：
                1. 类名必须是 Solution
                2. 必须包含 public static void main(String[] args) throws Exception
                3. 必须从标准输入读取数据
                4. 必须向标准输出打印结果
                5. 使用 Java 标准库即可
                6. 代码要适合在线判题系统
                7. 不要输出 Markdown 解释
                8. 不要使用 package 声明
                9. 只输出 Java 代码本身
                """;

        String userPrompt = """
                原始题目：

                %s

                题目解析：

                %s

                解题思路：

                %s

                请生成完整 Java 代码。
                """.formatted(
                context.originalProblem,
                context.parsedRequirement,
                context.solutionPlan
        );

        return ask(systemPrompt, userPrompt);
    }
}

class TestCaseAgent extends BaseAgent {

    public TestCaseAgent(LLMClient llmClient, TokenTracker tokenTracker) {
        super(llmClient, tokenTracker);
    }

    @Override
    public String run(TaskContext context) throws Exception {
        String systemPrompt = """
                你是 Java 编程题测试用例生成 Agent。
                请根据题目和生成代码设计测试用例。

                请输出：
                1. 普通测试用例
                2. 边界测试用例
                3. 特殊测试用例
                4. 每个测试用例的输入
                5. 每个测试用例的期望输出
                6. 测试目的

                不要修改代码。
                """;

        String userPrompt = """
                原始题目：

                %s

                生成的 Java 代码：

                %s

                请生成测试用例。
                """.formatted(context.originalProblem, context.generatedCode);

        return ask(systemPrompt, userPrompt);
    }
}

class CodeReviewAgent extends BaseAgent {

    public CodeReviewAgent(LLMClient llmClient, TokenTracker tokenTracker) {
        super(llmClient, tokenTracker);
    }

    @Override
    public String run(TaskContext context) throws Exception {
        String systemPrompt = """
                你是 Java 代码审查 Agent。
                请检查生成的 Java 代码是否存在问题。

                请重点检查：
                1. 是否符合题目要求
                2. 输入输出是否正确
                3. 是否存在边界情况错误
                4. 时间复杂度是否合理
                5. 空间复杂度是否合理
                6. 代码风格是否清晰
                7. 是否有潜在异常

                请给出明确的审查结论。
                """;

        String userPrompt = """
                原始题目：

                %s

                题目解析：

                %s

                解题思路：

                %s

                生成代码：

                %s

                测试用例：

                %s

                请进行代码审查。
                """.formatted(
                context.originalProblem,
                context.parsedRequirement,
                context.solutionPlan,
                context.generatedCode,
                context.testCases
        );

        return ask(systemPrompt, userPrompt);
    }
}

interface LLMClient {
    String chat(String systemPrompt, String userPrompt) throws Exception;
}

class HttpLLMClient implements LLMClient {

    private final String apiKey;
    private final String baseUrl;
    private final String model;
    private final HttpClient httpClient;

    public HttpLLMClient(String apiKey, String baseUrl, String model) {
        this.apiKey = apiKey;
        this.baseUrl = baseUrl;
        this.model = model;
        this.httpClient = HttpClient.newHttpClient();
    }

    @Override
    public String chat(String systemPrompt, String userPrompt) throws Exception {
        String requestBody = buildRequestBody(systemPrompt, userPrompt);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(requestBody, StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(
                request,
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
        );

        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            throw new IOException("模型接口调用失败，状态码：" + response.statusCode()
                    + "\n响应内容：\n" + response.body());
        }

        return JsonUtils.extractFirstContent(response.body());
    }

    private String buildRequestBody(String systemPrompt, String userPrompt) {
        return "{"
                + "\"model\":\"" + JsonUtils.escape(model) + "\","
                + "\"temperature\":0.2,"
                + "\"messages\":["
                + "{"
                + "\"role\":\"system\","
                + "\"content\":\"" + JsonUtils.escape(systemPrompt) + "\""
                + "},"
                + "{"
                + "\"role\":\"user\","
                + "\"content\":\"" + JsonUtils.escape(userPrompt) + "\""
                + "}"
                + "]"
                + "}";
    }
}

class LocalTemplateLLMClient implements LLMClient {

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        String text = (systemPrompt + "\n" + userPrompt).toLowerCase();

        if (systemPrompt.contains("题目解析")) {
            return parseProblem();
        }

        if (systemPrompt.contains("解题规划")) {
            return planSolution();
        }

        if (systemPrompt.contains("代码生成")) {
            return generateCode(text);
        }

        if (systemPrompt.contains("测试用例")) {
            return generateTests(text);
        }

        if (systemPrompt.contains("代码审查")) {
            return reviewCode();
        }

        return "本地模板模型无法识别该任务。";
    }

    private String parseProblem() {
        return """
                1. 问题目标：
                   根据题目输入的数据，计算并输出指定结果。

                2. 输入格式：
                   通常从标准输入读取整数、字符串、数组或多行数据。

                3. 输出格式：
                   按题目要求输出一个或多个结果。

                4. 数据范围和约束：
                   需要根据题目中的范围选择 int、long、数组、集合或其他数据结构。

                5. 边界情况：
                   - 输入为空或最小规模
                   - 数据为 0 或负数
                   - 数组长度为 1
                   - 多个答案或无答案情况
                   - 结果可能溢出 int 的情况

                6. 容易出错的地方：
                   - Scanner 和 BufferedReader 的读取方式混用
                   - 输出格式多空格或少换行
                   - int 溢出
                   - 边界条件漏判
                """;
    }

    private String planSolution() {
        return """
                1. 核心算法思想：
                   先读取输入，再根据题目要求选择合适的算法处理数据，最后输出结果。

                2. 关键步骤：
                   - 使用 BufferedReader 或 Scanner 读取输入
                   - 将输入转换为需要的数据类型
                   - 根据题目逻辑进行计算
                   - 使用 StringBuilder 拼接输出，避免频繁打印
                   - 按格式输出最终结果

                3. 时间复杂度：
                   取决于题目规模。一般基础题为 O(n)，排序题为 O(n log n)，双重循环为 O(n^2)。

                4. 空间复杂度：
                   通常为 O(1) 或 O(n)，取决于是否需要数组、哈希表等额外结构。

                5. Java 实现注意点：
                   - 大数据量输入建议使用 BufferedReader
                   - 大整数结果考虑 long
                   - 输出多行结果建议使用 StringBuilder
                   - 在线判题代码不要写 package
                """;
    }

    private String generateCode(String text) {
        if (containsAny(text, "两个整数", "两数之和", "a+b", "a + b", "求和", "sum of two")) {
            return """
                    import java.io.BufferedReader;
                    import java.io.InputStreamReader;
                    import java.util.StringTokenizer;

                    public class Solution {
                        public static void main(String[] args) throws Exception {
                            BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
                            String line = br.readLine();

                            while (line != null && line.trim().isEmpty()) {
                                line = br.readLine();
                            }

                            if (line == null) {
                                return;
                            }

                            StringTokenizer st = new StringTokenizer(line);
                            long a = Long.parseLong(st.nextToken());
                            long b = Long.parseLong(st.nextToken());

                            System.out.print(a + b);
                        }
                    }
                    """;
        }

        if (containsAny(text, "最大值", "最大数", "maximum", "max")) {
            return """
                    import java.io.BufferedReader;
                    import java.io.InputStreamReader;
                    import java.util.StringTokenizer;

                    public class Solution {
                        public static void main(String[] args) throws Exception {
                            BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
                            int n = Integer.parseInt(br.readLine().trim());

                            StringTokenizer st = new StringTokenizer(br.readLine());
                            long max = Long.MIN_VALUE;

                            for (int i = 0; i < n; i++) {
                                long x = Long.parseLong(st.nextToken());
                                if (x > max) {
                                    max = x;
                                }
                            }

                            System.out.print(max);
                        }
                    }
                    """;
        }

        if (containsAny(text, "阶乘", "factorial")) {
            return """
                    import java.io.BufferedReader;
                    import java.io.InputStreamReader;
                    import java.math.BigInteger;

                    public class Solution {
                        public static void main(String[] args) throws Exception {
                            BufferedReader br = new BufferedReader(new InputStreamReader(System.in));
                            int n = Integer.parseInt(br.readLine().trim());

                            BigInteger ans = BigInteger.ONE;
                            for (int i = 2; i <= n; i++) {
                                ans = ans.multiply(BigInteger.valueOf(i));
                            }

                            System.out.print(ans);
                        }
                    }
                    """;
        }

        return """
                import java.io.BufferedReader;
                import java.io.InputStreamReader;

                public class Solution {
                    public static void main(String[] args) throws Exception {
                        BufferedReader br = new BufferedReader(new InputStreamReader(System.in));

                        /*
                         * 当前处于本地模板模式。
                         * 由于没有接入真实大模型，系统无法针对任意题目生成精确代码。
                         * 接入模型接口后，本 Agent 会根据题目自动生成对应 Java 解法。
                         */

                        System.out.print("");
                    }
                }
                """;
    }

    private String generateTests(String text) {
        if (containsAny(text, "两个整数", "两数之和", "a+b", "a + b", "求和")) {
            return """
                    测试用例 1：普通正数
                    输入：
                    1 2
                    期望输出：
                    3
                    测试目的：验证基本加法。

                    测试用例 2：包含 0
                    输入：
                    0 5
                    期望输出：
                    5
                    测试目的：验证 0 的处理。

                    测试用例 3：包含负数
                    输入：
                    -3 7
                    期望输出：
                    4
                    测试目的：验证负数加法。

                    测试用例 4：较大数字
                    输入：
                    1000000000 1000000000
                    期望输出：
                    2000000000
                    测试目的：验证使用 long 避免溢出风险。
                    """;
        }

        return """
                测试用例设计建议：

                1. 普通用例：
                   使用题目样例或正常规模输入，验证基本逻辑。

                2. 边界用例：
                   使用最小输入规模，例如 n = 0、n = 1 或空字符串等情况。

                3. 极限用例：
                   使用最大数据规模，检查时间复杂度和空间复杂度是否可接受。

                4. 特殊用例：
                   包括重复数据、负数、0、有序数据、逆序数据、无解情况等。
                """;
    }

    private String reviewCode() {
        return """
                代码审查结论：

                1. 代码结构：
                   生成代码采用 Solution 类，适合在线判题系统。

                2. 输入输出：
                   使用标准输入和标准输出，符合大多数 Java 编程题要求。

                3. 边界情况：
                   需要结合具体题目进一步检查边界数据，例如空输入、最小值、最大值和异常格式。

                4. 时间复杂度：
                   本地模板无法对任意题目进行精确复杂度验证。接入模型接口后可进行更准确审查。

                5. 风险提示：
                   当前如果未配置模型接口，只能生成少量常见题型的模板代码。
                   对复杂题目，建议接入真实大模型接口后使用。
                """;
    }

    private boolean containsAny(String text, String... keywords) {
        for (String keyword : keywords) {
            if (text.contains(keyword.toLowerCase())) {
                return true;
            }
        }
        return false;
    }
}

class TokenTracker {

    private int estimatedInputTokens = 0;
    private int estimatedOutputTokens = 0;
    private int callCount = 0;

    public void add(String input, String output) {
        callCount++;
        estimatedInputTokens += estimateTokens(input);
        estimatedOutputTokens += estimateTokens(output);
    }

    private int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }

        int chineseChars = 0;
        int otherChars = 0;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '\u4e00' && c <= '\u9fa5') {
                chineseChars++;
            } else {
                otherChars++;
            }
        }

        return chineseChars + Math.max(1, otherChars / 4);
    }

    public String report() {
        int total = estimatedInputTokens + estimatedOutputTokens;

        return """
                调用次数：%d
                预计输入 Token：%d
                预计输出 Token：%d
                预计总 Token：%d

                Token Plan：
                1. 题目解析阶段只传原始题目，控制上下文长度。
                2. 解题规划阶段只传题目和解析结果，避免重复传入无关内容。
                3. 代码生成阶段传题目、解析和规划，是主要 Token 消耗阶段。
                4. 测试用例阶段只传题目和代码，避免再次传入完整推理过程。
                5. 代码审查阶段汇总核心结果，用于最终质量检查。
                6. 简单题可以使用轻量模型，复杂题再切换高级模型。
                """.formatted(callCount, estimatedInputTokens, estimatedOutputTokens, total);
    }
}

class CodeBlockCleaner {

    public static String clean(String text) {
        if (text == null) {
            return "";
        }

        String trimmed = text.trim();

        if (!trimmed.contains("```")) {
            return trimmed;
        }

        int first = trimmed.indexOf("```");
        int start = trimmed.indexOf('\n', first);

        if (start == -1) {
            return trimmed;
        }

        int last = trimmed.lastIndexOf("```");

        if (last <= start) {
            return trimmed;
        }

        return trimmed.substring(start + 1, last).trim();
    }
}

class JsonUtils {

    public static String escape(String value) {
        if (value == null) {
            return "";
        }

        StringBuilder sb = new StringBuilder();

        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);

            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 32) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
                }
            }
        }

        return sb.toString();
    }

    public static String extractFirstContent(String json) {
        String key = "\"content\"";
        int index = json.indexOf(key);

        while (index >= 0) {
            int colon = json.indexOf(':', index + key.length());
            if (colon < 0) {
                break;
            }

            int quote = findNextQuote(json, colon + 1);
            if (quote < 0) {
                break;
            }

            String value = parseJsonString(json, quote);

            if (value != null && !value.trim().isEmpty()) {
                return value;
            }

            index = json.indexOf(key, index + key.length());
        }

        return json;
    }

    private static int findNextQuote(String json, int start) {
        for (int i = start; i < json.length(); i++) {
            if (json.charAt(i) == '"') {
                return i;
            }
        }
        return -1;
    }

    private static String parseJsonString(String json, int quoteIndex) {
        StringBuilder sb = new StringBuilder();

        for (int i = quoteIndex + 1; i < json.length(); i++) {
            char c = json.charAt(i);

            if (c == '"') {
                return sb.toString();
            }

            if (c == '\\') {
                if (i + 1 >= json.length()) {
                    break;
                }

                char next = json.charAt(++i);

                switch (next) {
                    case '"' -> sb.append('"');
                    case '\\' -> sb.append('\\');
                    case '/' -> sb.append('/');
                    case 'b' -> sb.append('\b');
                    case 'f' -> sb.append('\f');
                    case 'n' -> sb.append('\n');
                    case 'r' -> sb.append('\r');
                    case 't' -> sb.append('\t');
                    case 'u' -> {
                        if (i + 4 < json.length()) {
                            String hex = json.substring(i + 1, i + 5);
                            try {
                                sb.append((char) Integer.parseInt(hex, 16));
                                i += 4;
                            } catch (NumberFormatException e) {
                                sb.append("\\u").append(hex);
                                i += 4;
                            }
                        }
                    }
                    default -> sb.append(next);
                }
            } else {
                sb.append(c);
            }
        }

        return sb.toString();
    }
}

class ConsolePrinter {

    public static void print(TaskContext context) {
        System.out.println("\n==============================");
        System.out.println("Java 作业辅助 Agent 运行结果");
        System.out.println("==============================");

        printSection("1. 题目解析", context.parsedRequirement);
        printSection("2. 解题思路", context.solutionPlan);
        printSection("3. 生成代码", context.generatedCode);
        printSection("4. 测试用例", context.testCases);
        printSection("5. 代码审查", context.reviewResult);
        printSection("6. Token Plan", context.tokenReport);
    }

    private static void printSection(String title, String content) {
        System.out.println("\n\n===== " + title + " =====\n");
        System.out.println(content);
    }
}
