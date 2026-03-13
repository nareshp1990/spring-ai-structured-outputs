# Spring AI Structured Outputs – Complete Reference Guide

A hands-on reference project for **Spring AI 2.0.0-M2** that demonstrates every
`StructuredOutputConverter` type, a custom logger advisor, and integration with a
**Docker AI Model Runner** running a local open-source LLM.

---

## Table of Contents

1. [What Are Structured Outputs?](#1-what-are-structured-outputs)
2. [Project Stack](#2-project-stack)
3. [Setup & Configuration](#3-setup--configuration)
4. [Docker AI Model Runner](#4-docker-ai-model-runner)
5. [Converter Types](#5-converter-types)
   - [BeanOutputConverter](#51-beanoutputconverter)
   - [MapOutputConverter](#52-mapoutputconverter)
   - [ListOutputConverter](#53-listoutputconverter)
6. [Logger Advisor](#6-logger-advisor)
7. [Running the Application](#7-running-the-application)
8. [API Endpoints & curl Examples](#8-api-endpoints--curl-examples)
9. [Key Learnings](#9-key-learnings)
10. [Troubleshooting](#10-troubleshooting)

---

## 1. What Are Structured Outputs?

By default, an LLM returns plain text. **Structured outputs** are the mechanism for
mapping that raw text into strongly-typed Java objects (records, lists, maps) that
your application can work with directly.

Spring AI achieves this through `StructuredOutputConverter<T>`, an interface that
combines two responsibilities:

```
StructuredOutputConverter<T>
    ├── FormatProvider          → getFormat() : String
    │       Produces instructions that are injected into the prompt to tell the model
    │       what JSON/text format to return.
    │
    └── Converter<String, T>   → convert(String) : T
            Parses the raw LLM response string into the target Java type T.
```

### Two-Phase Lifecycle

```
 User Prompt
      │
      ▼
 [FormatProvider.getFormat()]  ──appended to──►  Prompt sent to LLM
                                                        │
                                                        ▼
                                                  LLM Response (String)
                                                        │
                                                        ▼
                                           [Converter.convert(String)]
                                                        │
                                                        ▼
                                              Typed Java Object  ✔
```

---

## 2. Project Stack

| Component            | Version        |
|----------------------|----------------|
| Java                 | 21             |
| Spring Boot          | 4.0.3          |
| Spring AI            | 2.0.0-M2       |
| Spring AI Starter    | `spring-ai-starter-model-openai` |
| LLM Backend          | Docker AI Model Runner (llama.cpp) |
| Model                | `ai/llama3.2` (Meta Llama 3.2) |

---

## 3. Setup & Configuration

### application.yaml

```yaml
spring:
  application:
    name: spring-ai-structured-outputs
  ai:
    openai:
      # Docker AI Model Runner — OpenAI-compatible local endpoint.
      # IMPORTANT: base-url must NOT include /v1 because Spring AI appends
      # the completions-path (/v1/chat/completions) automatically.
      base-url: http://localhost:12434/engines/llama.cpp
      api-key: unused          # local runners ignore the key
      chat:
        options:
          model: ai/llama3.2
          temperature: 0.1     # low temperature = deterministic, structured output
          max-tokens: 2048     # ensure complete JSON responses

logging:
  level:
    com.example.ai: DEBUG      # enables LoggerAdvisor output
    org.springframework.ai: INFO
```

### pom.xml dependencies

```xml
<dependency>
    <groupId>org.springframework.ai</groupId>
    <artifactId>spring-ai-starter-model-openai</artifactId>
</dependency>
```

The OpenAI starter includes `ChatClient`, all converters, and auto-configuration for
connecting to any OpenAI-compatible endpoint.

---

## 4. Docker AI Model Runner

Docker Desktop (≥ 4.40) ships with a built-in **AI Model Runner** that exposes an
OpenAI-compatible REST API backed by **llama.cpp**.

### Start / verify the runner

```bash
# List available models
curl http://localhost:12434/engines/llama.cpp/v1/models

# Pull a model (one-time)
docker model pull ai/llama3.2

# Quick smoke-test
curl http://localhost:12434/engines/llama.cpp/v1/chat/completions \
  -H "Content-Type: application/json" \
  -d '{
    "model": "ai/llama3.2",
    "messages": [{"role":"user","content":"Say hello in JSON"}],
    "max_tokens": 50
  }'
```

### URL anatomy

```
http://localhost:12434          ← host:port of Docker model runner
          /engines/llama.cpp    ← llama.cpp engine prefix
          /v1                   ← OpenAI API version (added by Spring AI via completions-path)
          /chat/completions     ← specific endpoint (added by Spring AI)
```

Spring AI configuration:
```yaml
# Correct — Spring AI appends /v1/chat/completions
base-url: http://localhost:12434/engines/llama.cpp

# WRONG — results in double /v1/v1/chat/completions → HTTP 404
# base-url: http://localhost:12434/engines/llama.cpp/v1
```

---

## 5. Converter Types

### 5.1 BeanOutputConverter

Converts the LLM JSON response into a Java **record or class** using Jackson.

Internally it:
1. Generates a **JSON Schema** from the Java type.
2. Appends `"Your response must be a valid JSON object matching the following schema…"` to the prompt.
3. Deserialises the JSON string into the target type.

#### Domain record

```java
@JsonPropertyOrder({"actor", "movies"})   // controls schema field order
public record ActorFilms(String actor, List<String> movies) {}
```

`@JsonPropertyOrder` is important — it makes the JSON Schema fields appear in a
predictable order, which helps the model produce correct output.

#### Implicit usage (recommended)

```java
// Spring AI creates the BeanOutputConverter internally
ActorFilms result = chatClient.prompt()
    .user(u -> u.text("List 5 movies for {actor}").param("actor", "Tom Hanks"))
    .call()
    .entity(ActorFilms.class);
```

#### Explicit usage (educational)

```java
BeanOutputConverter<ActorFilms> converter = new BeanOutputConverter<>(ActorFilms.class);

// Inspect what gets injected into the prompt:
String formatInstructions = converter.getFormat();
// → "Your response should be in JSON format. Do not include any explanations…
//    The JSON schema is: {"$schema":…,"type":"object","properties":{"actor":…}}"

String raw = chatClient.prompt()
    .user(u -> u.text("List 5 movies for {actor}.\n{format}")
        .param("actor", "Tom Hanks")
        .param("format", formatInstructions))
    .call()
    .content();                          // raw string from LLM

ActorFilms result = converter.convert(raw);  // manual conversion step
```

#### List of beans (ParameterizedTypeReference)

When the target type is generic (e.g., `List<BookRecommendation>`), Java type erasure
prevents using `.class`. Use `ParameterizedTypeReference` instead:

```java
List<BookRecommendation> books = chatClient.prompt()
    .user(u -> u.text("Recommend 5 mystery books with full details.")
    .call()
    .entity(new ParameterizedTypeReference<List<BookRecommendation>>() {});
```

---

### 5.2 MapOutputConverter

Converts the LLM response into `Map<String, Object>`.

**Key difference from BeanOutputConverter:** `MapOutputConverter.getFormat()` returns
an **empty string** in Spring AI 2.x. The model is NOT automatically told to return JSON.
You must explicitly request JSON in your prompt.

The converter's `convert()` method:
- Strips markdown code fences (` ```json … ``` `) automatically.
- Parses the resulting string as a JSON object via Jackson.

```java
MapOutputConverter converter = new MapOutputConverter();

String raw = chatClient.prompt()
    .user(u -> u.text("""
            Provide facts about {country}.
            Return ONLY a raw JSON object with these keys:
            capital, population (integer), currency, officialLanguage, continent.
            No markdown, no explanation — just the JSON object.
            """)
            .param("country", "Japan"))
    .call()
    .content();                          // get raw LLM output

Map<String, Object> facts = converter.convert(raw);
// → {"capital": "Tokyo", "population": 125000000, "currency": "Yen", …}
```

**When to use MapOutputConverter vs BeanOutputConverter:**

| | MapOutputConverter | BeanOutputConverter |
|---|---|---|
| Schema | Dynamic (no schema) | Fixed (Java type) |
| Type safety | ❌ | ✔ |
| Unknown keys at compile time | ✔ | ❌ |
| Nested objects | ❌ (flat only) | ✔ |

---

### 5.3 ListOutputConverter

Converts the LLM response into `List<String>`.

`getFormat()` returns:
```
Respond with only a list of comma-separated values, without any leading or trailing text.
Example format: foo, bar, baz
```

This is a meaningful format string — unlike `MapOutputConverter` — so the `.entity(converter)`
shortcut works without extra prompt engineering.

```java
ListOutputConverter converter = new ListOutputConverter(new DefaultConversionService());

// entity(converter) appends the format instruction automatically.
// Do NOT also embed {format} in the user text — it would appear twice.
List<String> languages = chatClient.prompt()
    .user(u -> u.text("Top {count} programming languages by popularity in 2024.")
            .param("count", 10))
    .call()
    .entity(converter);
// → ["Python", "JavaScript", "Java", "C++", …]
```

**Common mistake:** Embedding `{format}` in the user text AND calling `.entity(converter)`:

```java
// ❌ WRONG — format appears twice, confuses the model
.user(u -> u.text("List languages. {format}").param("format", converter.getFormat()))
.call()
.entity(converter)   // ← also adds getFormat() internally

// ✔ CORRECT — let entity(converter) add the format automatically
.user(u -> u.text("List languages."))
.call()
.entity(converter)
```

---

## 6. Logger Advisor

The `LoggerAdvisor` is a custom **Spring AI advisor** that logs every LLM call.

### How Spring AI Advisors Work

Advisors follow an **around-advice pattern** (like Spring AOP `@Around`):

```
chatClient.call()
      │
      ▼
  LoggerAdvisor.adviseCall()
      ├── PRE:  log outgoing prompt messages
      ├── chain.nextCall(request)   ← calls the next advisor or the actual LLM
      └── POST: log response content + token usage + duration
```

Multiple advisors form a chain. `getOrder()` controls position: lower value = earlier in chain.

### API in Spring AI 2.0.0-M2

```java
// Interface changed between versions:
// Spring AI 1.x: CallAroundAdvisor + aroundCall() + chain.nextAroundCall()
// Spring AI 2.x: CallAdvisor     + adviseCall() + chain.nextCall()

public class LoggerAdvisor implements CallAdvisor {

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request,
                                         CallAdvisorChain chain) {
        // PRE: inspect outgoing request
        request.prompt().getInstructions()
            .forEach(msg -> log.debug("[{}] {}", msg.getMessageType(), msg.getText()));

        long start = System.currentTimeMillis();

        // DELEGATE: invoke the LLM (or next advisor)
        ChatClientResponse response = chain.nextCall(request);

        // POST: inspect incoming response
        log.debug("Duration: {}ms", System.currentTimeMillis() - start);
        log.debug("Content: {}", response.chatResponse().getResult().getOutput().getText());

        var usage = response.chatResponse().getMetadata().getUsage();
        log.debug("Tokens — prompt: {}, completion: {}, total: {}",
            usage.getPromptTokens(), usage.getCompletionTokens(), usage.getTotalTokens());

        return response;
    }
}
```

### Registering the Advisor

```java
@Service
public class StructuredOutputService {

    private final ChatClient chatClient;

    public StructuredOutputService(ChatClient.Builder builder) {
        this.chatClient = builder
            .defaultAdvisors(new LoggerAdvisor())  // applied to every call
            .build();
    }
}
```

`defaultAdvisors()` registers advisors that run on **every** call made through this
`ChatClient` instance. You can also add per-call advisors:

```java
chatClient.prompt()
    .advisors(new LoggerAdvisor())   // only this specific call
    .user("Hello")
    .call()
    .content();
```

---

## 7. Running the Application

### Prerequisites

- Java 21+
- Maven (or use `./mvnw`)
- Docker Desktop with AI Model Runner enabled and `ai/llama3.2` pulled

```bash
# Pull the model if not already available
docker model pull ai/llama3.2
```

### Start

```bash
./mvnw spring-boot:run
```

The app starts on port **8080**. You should see in the logs:

```
Started SpringAiStructuredOutputsApplication in 0.6 seconds
```

---

## 8. API Endpoints & curl Examples

### BeanOutputConverter (implicit)
```bash
curl "http://localhost:8080/api/structured/actors/Tom%20Hanks/films"
```
```json
{
  "actor": "Tom Hanks",
  "movies": ["Forrest Gump", "Philadelphia", "Apollo 13", "Saving Private Ryan", "Cast Away"]
}
```

### BeanOutputConverter (explicit — see format instructions in DEBUG logs)
```bash
curl "http://localhost:8080/api/structured/actors/Meryl%20Streep/films/explicit"
```

### BeanOutputConverter — List of beans
```bash
curl "http://localhost:8080/api/structured/books?genre=mystery&count=3"
```
```json
[
  {"title": "And Then There Were None", "author": "Agatha Christie", "genre": "Mystery", ...},
  ...
]
```

### BeanOutputConverter — nested object (Recipe)
```bash
curl "http://localhost:8080/api/structured/recipes/pasta%20carbonara"
```
```json
{
  "name": "Pasta Carbonara",
  "description": "...",
  "ingredients": ["12 oz spaghetti", "6 slices bacon", ...],
  "steps": ["Boil water...", ...],
  "prepTimeMinutes": 20,
  "servings": 4
}
```

### MapOutputConverter
```bash
curl "http://localhost:8080/api/structured/countries/Japan/facts"
```
```json
{
  "capital": "Tokyo",
  "population": 125000000,
  "currency": "Japanese Yen",
  "officialLanguage": "Japanese",
  "continent": "Asia"
}
```

### ListOutputConverter — programming languages
```bash
curl "http://localhost:8080/api/structured/languages?count=10"
```
```json
["JavaScript", "Python", "Java", "C++", "C#", "TypeScript", "Go", "Rust", "Kotlin", "Swift"]
```

### ListOutputConverter — countries
```bash
curl "http://localhost:8080/api/structured/continents/Europe/countries"
```

---

## 9. Key Learnings

### 1. base-url must NOT include `/v1`

Spring AI's OpenAI client appends `completions-path` (default: `/v1/chat/completions`)
to `base-url`. Including `/v1` in `base-url` causes a double `/v1/v1/...` → HTTP 404.

```yaml
# ✔ Correct
base-url: http://localhost:12434/engines/llama.cpp

# ❌ Wrong — causes HTTP 404
base-url: http://localhost:12434/engines/llama.cpp/v1
```

### 2. MapOutputConverter requires explicit JSON prompt instructions

`MapOutputConverter.getFormat()` returns an **empty string** in Spring AI 2.x. The model
will not know to return JSON unless you explicitly ask in the prompt. Always include
something like: `"Return ONLY a raw JSON object. No markdown, no explanation."`

### 3. Avoid double format injection with ListOutputConverter

When using `.entity(converter)`, Spring AI calls `converter.getFormat()` and appends it
to the prompt internally. If you also embed `{format}` in the user text, the instruction
appears twice and can confuse the model. Use one approach or the other.

### 4. @JsonPropertyOrder improves JSON Schema quality

Adding `@JsonPropertyOrder` to your records controls the field order in the generated
JSON Schema, making it clearer for the model and easier to verify the output:

```java
@JsonPropertyOrder({"actor", "movies"})
public record ActorFilms(String actor, List<String> movies) {}
```

### 5. Set max-tokens to prevent truncated JSON

Without a `max-tokens` limit, some model runners use a very low default. For complex
objects (recipes, book lists), this causes incomplete JSON responses that fail to parse.
Set `max-tokens: 2048` (or higher) as a safe default.

### 6. Advisor API changed between Spring AI 1.x and 2.x

| | Spring AI 1.x | Spring AI 2.0.0-M2 |
|---|---|---|
| Interface | `CallAroundAdvisor` | `CallAdvisor` |
| Method | `aroundCall(request, chain)` | `adviseCall(request, chain)` |
| Delegate | `chain.nextAroundCall(request)` | `chain.nextCall(request)` |
| Package | `advisor.api` | `advisor.api` (same) |

### 7. ParameterizedTypeReference for generic types

Java type erasure means `List<BookRecommendation>.class` doesn't exist. Use
`ParameterizedTypeReference` to preserve generic type information at runtime:

```java
.entity(new ParameterizedTypeReference<List<BookRecommendation>>() {})
```

### 8. Best-effort approach

Spring AI structured outputs are **best-effort**: if the LLM ignores format instructions
or produces malformed JSON, you'll get a `MessageConversionException` or similar at
runtime. Consider wrapping calls in try-catch and adding retry logic for production use.
The built-in `StructuredOutputValidationAdvisor` can help validate responses before
conversion.

---

## 10. Troubleshooting

### HTTP 404 from Docker model runner

**Cause:** `base-url` includes `/v1` which causes Spring AI to append `/v1/chat/completions`
producing the double `/v1/v1/...` path.

**Fix:** Remove `/v1` from `base-url`:
```yaml
base-url: http://localhost:12434/engines/llama.cpp  # ✔
```

---

### JSON parse error (Unexpected end-of-input)

**Cause 1:** Model response was truncated due to low token limit.
**Fix:** Add `max-tokens: 2048` to `spring.ai.openai.chat.options`.

**Cause 2:** Model returned plain text instead of JSON (no format instructions).
**Fix:** For `MapOutputConverter`, explicitly include JSON instructions in the prompt.

---

### ListOutputConverter returns model preamble text in the list

**Cause:** Format instructions injected twice (manual `{format}` + `.entity(converter)`),
causing the model to add preamble before the comma-separated list. The preamble gets
parsed as list items.

**Fix:** Remove manual `{format}` from the user text and use only `.entity(converter)`:
```java
// ✔
chatClient.prompt()
    .user("List top 10 languages.")
    .call()
    .entity(converter);
```

---

### NoSuchMethodError / ClassNotFoundException for advisor classes

**Cause:** Spring AI 2.0.0-M2 renamed `CallAroundAdvisor` → `CallAdvisor` and
`aroundCall` → `adviseCall`.

**Fix:** Update to the new API:
```java
// Import
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;

// Method signature
public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
    var response = chain.nextCall(request);  // not nextAroundCall
    return response;
}
```

---

### App starts but no DEBUG logs from LoggerAdvisor

**Cause:** Log level for your package is not set to DEBUG.

**Fix:**
```yaml
logging:
  level:
    com.example.ai: DEBUG
```

---

## Project Structure

```
src/main/java/com/example/ai/
├── SpringAiStructuredOutputsApplication.java   # Spring Boot entry point
├── advisor/
│   └── LoggerAdvisor.java                      # Custom CallAdvisor for observability
├── controller/
│   └── StructuredOutputController.java         # REST API (7 endpoints)
├── model/
│   ├── ActorFilms.java                         # BeanOutputConverter demo (simple)
│   ├── BookRecommendation.java                 # BeanOutputConverter demo (list of beans)
│   └── Recipe.java                             # BeanOutputConverter demo (nested lists)
└── service/
    └── StructuredOutputService.java            # All converter examples with comments

src/main/resources/
└── application.yaml                            # Docker model runner + Spring AI config
```
