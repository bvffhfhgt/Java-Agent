# Java Homework Agent

一个面向 Java 编程作业的多 Agent 辅助工具。

它可以完成以下流程：

1. 解析编程题要求
2. 生成解题思路
3. 生成 Java 解法代码
4. 生成测试用例
5. 审查代码质量
6. 估算 Token 消耗并输出 Token Plan

项目支持两种运行模式：

- **本地模板模式**：不需要 API Key，可直接运行，但只能处理少量常见题型。
- **LLM 接口模式**：配置兼容 Chat Completions 风格的模型接口后，可以根据任意题目生成更完整的代码和分析。

## 项目结构

```text
java-homework-agent/
├── .github/workflows/java-ci.yml
├── examples/a_plus_b.txt
├── src/main/java/Main.java
├── .gitignore
├── LICENSE
├── pom.xml
└── README.md
```

## 环境要求

- JDK 17 或以上
- Maven 3.8 或以上

## 直接运行

```bash
mvn clean package
java -jar target/java-homework-agent-1.0.0.jar
```

运行后输入题目，最后单独输入一行：

```text
END
```

示例输入：

```text
输入两个整数 a 和 b，输出它们的和。
END
```

程序会在当前目录生成：

```text
agent-output/Solution.java
agent-output/analysis.md
```

## 使用示例文件运行

Linux / macOS：

```bash
mvn clean package
java -jar target/java-homework-agent-1.0.0.jar < examples/a_plus_b.txt
```

Windows PowerShell：

```powershell
mvn clean package
Get-Content examples/a_plus_b.txt | java -jar target/java-homework-agent-1.0.0.jar
```

## 配置真实模型接口

如果你的模型接口兼容 Chat Completions 风格，可以配置以下环境变量：

```bash
export LLM_API_KEY="你的 API Key"
export LLM_BASE_URL="你的模型接口地址"
export LLM_MODEL="你的模型名称"
```

Windows PowerShell：

```powershell
$env:LLM_API_KEY="你的 API Key"
$env:LLM_BASE_URL="你的模型接口地址"
$env:LLM_MODEL="你的模型名称"
```

然后运行：

```bash
mvn clean package
java -jar target/java-homework-agent-1.0.0.jar
```

## Agent 流程说明

### 1. ProblemParserAgent

负责提取题目目标、输入格式、输出格式、数据范围、边界情况和容易出错的地方。

### 2. SolutionPlannerAgent

负责生成算法思路、关键步骤、时间复杂度、空间复杂度和 Java 实现注意点。

### 3. CodeGeneratorAgent

负责生成符合在线判题要求的 Java 代码。生成的代码会保存为：

```text
agent-output/Solution.java
```

### 4. TestCaseAgent

负责生成普通用例、边界用例、特殊用例和预期输出。

### 5. CodeReviewAgent

负责检查代码是否符合题意、输入输出是否正确、复杂度是否合理、是否存在潜在异常。

## Token Plan

项目内置了简单的 Token 估算器，用于统计：

- 调用次数
- 预计输入 Token
- 预计输出 Token
- 预计总 Token

默认策略：

1. 题目解析阶段只传原始题目。
2. 解题规划阶段只传题目和解析结果。
3. 代码生成阶段传题目、解析和规划。
4. 测试用例阶段只传题目和代码。
5. 代码审查阶段汇总核心结果。
6. 简单题使用轻量模型，复杂题再切换高级模型。

## 注意事项

本项目的 `JsonUtils.extractFirstContent` 是轻量 JSON 解析实现，仅用于演示兼容接口的基本流程。正式项目建议替换为 Jackson、Gson 等 JSON 库。

## License

MIT
