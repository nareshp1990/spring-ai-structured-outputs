package com.example.ai.service;

import com.example.ai.advisor.LoggerAdvisor;
import com.example.ai.model.ActorFilms;
import com.example.ai.model.BookRecommendation;
import com.example.ai.model.Recipe;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.ai.converter.ListOutputConverter;
import org.springframework.ai.converter.MapOutputConverter;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;

/**
 * Demonstrates all three Spring AI StructuredOutputConverter types:
 *
 * <ol>
 *   <li>{@link BeanOutputConverter} – converts JSON into a Java record/class.</li>
 *   <li>{@link MapOutputConverter}  – converts JSON into a {@code Map<String,Object>}.</li>
 *   <li>{@link ListOutputConverter} – converts a comma-delimited list into {@code List<String>}.</li>
 * </ol>
 *
 * <p>Every converter implements {@link org.springframework.ai.converter.StructuredOutputConverter},
 * which extends two interfaces:
 * <ul>
 *   <li>{@code FormatProvider}  – supplies format instructions that are appended to the user prompt.</li>
 *   <li>{@code Converter<String,T>} – converts the raw LLM string response into the target type.</li>
 * </ul>
 *
 * <p>The {@link ChatClient} fluent API provides two integration styles:
 * <ul>
 *   <li><b>Implicit</b>: {@code .entity(MyClass.class)} – Spring AI wires up a
 *       {@link BeanOutputConverter} internally, appends format instructions, and converts.</li>
 *   <li><b>Explicit</b>: create the converter yourself, call {@code converter.getFormat()} to
 *       embed instructions in the prompt, then pass the converter to {@code .entity(converter)}.</li>
 * </ul>
 */
@Slf4j
@Service
public class StructuredOutputService {

    private final ChatClient chatClient;

    public StructuredOutputService(ChatClient.Builder chatClientBuilder) {
        this.chatClient = chatClientBuilder
                // Register our custom logger advisor on every call made through this client.
                .defaultAdvisors(new LoggerAdvisor())
                .build();
    }

    // ──────────────────────────────────────────────────────────────────────
    // 1. BeanOutputConverter – IMPLICIT via entity(Class)
    //    Spring AI: creates BeanOutputConverter<ActorFilms> internally,
    //    generates a JSON schema, appends format instructions, and converts.
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Uses the ChatClient's built-in {@code entity(Class)} shortcut.
     * Spring AI automatically:
     * <ol>
     *   <li>Generates a JSON Schema for {@link ActorFilms}.</li>
     *   <li>Appends "Your response must be a valid JSON object matching …" to the prompt.</li>
     *   <li>Deserialises the LLM response into an {@link ActorFilms} instance.</li>
     * </ol>
     */
    public ActorFilms getActorFilms(String actor) {
        log.info(">>> [BeanOutputConverter – implicit] actor={}", actor);
        return chatClient.prompt()
                .user(u -> u.text("Generate a list of 5 notable movies for the actor: {actor}")
                        .param("actor", actor))
                .call()
                .entity(ActorFilms.class);
    }

    // ──────────────────────────────────────────────────────────────────────
    // 2. BeanOutputConverter – EXPLICIT: show the format string in action
    //    Useful when you want to inspect or customise the JSON schema.
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Explicitly creates a {@link BeanOutputConverter}, exposes the format instructions
     * so they can be logged / inspected, and embeds them in the user prompt via a
     * template parameter {@code {format}}.
     */
    public ActorFilms getActorFilmsExplicit(String actor) {
        log.info(">>> [BeanOutputConverter – explicit] actor={}", actor);

        BeanOutputConverter<ActorFilms> converter = new BeanOutputConverter<>(ActorFilms.class);

        // getFormat() returns a human-readable instruction + the JSON schema.
        // Embedding it in the prompt tells the model *exactly* what JSON to produce.
        String formatInstructions = converter.getFormat();
        log.debug("Format instructions injected into prompt:\n{}", formatInstructions);

        String content = chatClient.prompt()
                .user(u -> u.text("""
                        Generate a list of 5 notable movies for the actor: {actor}.

                        {format}
                        """)
                        .param("actor", actor)
                        .param("format", formatInstructions))
                .call()
                .content();

        // Manually convert the raw string into ActorFilms.
        return converter.convert(content);
    }

    // ──────────────────────────────────────────────────────────────────────
    // 3. BeanOutputConverter – List of beans via ParameterizedTypeReference
    //    Needed when the target type is generic (e.g. List<BookRecommendation>).
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Demonstrates converting an LLM response into a {@code List<BookRecommendation>}.
     * Because of Java type erasure, generics require a {@link ParameterizedTypeReference}
     * instead of a plain {@code .class} literal.
     */
    public List<BookRecommendation> getBookRecommendations(String genre, int count) {
        log.info(">>> [BeanOutputConverter – List<Bean>] genre={}, count={}", genre, count);
        return chatClient.prompt()
                .user(u -> u.text("""
                        Recommend {count} books in the {genre} genre.
                        For each book provide: title, author, genre, a short description,
                        year published, and a rating out of 10.
                        """)
                        .param("genre", genre)
                        .param("count", count))
                .call()
                .entity(new ParameterizedTypeReference<List<BookRecommendation>>() {});
    }

    // ──────────────────────────────────────────────────────────────────────
    // 4. BeanOutputConverter – Nested object (Recipe with List<String> fields)
    // ──────────────────────────────────────────────────────────────────────

    /**
     * Shows that {@link BeanOutputConverter} handles records with nested
     * {@code List<String>} fields (ingredients, steps) automatically via
     * JSON Schema generation.
     */
    public Recipe getRecipe(String dish) {
        log.info(">>> [BeanOutputConverter – nested object] dish={}", dish);
        return chatClient.prompt()
                .user(u -> u.text("""
                        Provide a recipe for {dish}.
                        Include: name, short description, list of ingredients,
                        preparation steps, prep time in minutes, and number of servings.
                        """)
                        .param("dish", dish))
                .call()
                .entity(Recipe.class);
    }

    // ──────────────────────────────────────────────────────────────────────
    // 5. MapOutputConverter – flexible key-value output
    //    Use when you don't know the keys in advance or want a dynamic schema.
    // ──────────────────────────────────────────────────────────────────────

    /**
     * {@link MapOutputConverter} instructs the model to return a flat JSON object
     * and deserialises it into a {@code Map<String,Object>}.
     *
     * <p>The format instructions ask for a JSON object with string keys and
     * primitive values (no nested objects).
     */
    public Map<String, Object> getCountryFacts(String country) {
        log.info(">>> [MapOutputConverter] country={}", country);

        // Note: MapOutputConverter.getFormat() returns an empty string in Spring AI 2.x —
        // it does NOT inject format instructions automatically. We must explicitly ask the
        // model to return a JSON object in the prompt. The converter's convert() method
        // handles stripping markdown code fences (```json ... ```) before parsing.
        MapOutputConverter converter = new MapOutputConverter();

        String raw = chatClient.prompt()
                .user(u -> u.text("""
                        Provide facts about {country}.
                        Return ONLY a raw JSON object with exactly these keys:
                        capital, population (integer), currency, officialLanguage, continent.
                        No markdown, no explanation, just the JSON object.
                        """)
                        .param("country", country))
                .call()
                .content();

        return converter.convert(raw);
    }

    // ──────────────────────────────────────────────────────────────────────
    // 6. ListOutputConverter – comma-delimited list → List<String>
    //    Simplest converter; great for quick enumerations.
    // ──────────────────────────────────────────────────────────────────────

    /**
     * {@link ListOutputConverter} instructs the model to return a comma-separated
     * list and splits it into a {@code List<String>}.
     *
     * <p>Note: it requires a {@link org.springframework.core.convert.ConversionService}
     * (typically {@link DefaultConversionService}) to do the final string-splitting.
     */
    /**
     * Demonstrates {@link ListOutputConverter} with the <b>implicit</b> approach:
     * do NOT embed {@code {format}} in the prompt manually. Instead, pass the converter
     * to {@code .entity(converter)} — Spring AI calls {@code converter.getFormat()} and
     * appends the instruction ("Respond with only a list of comma-separated values…")
     * to the prompt automatically before invoking the LLM.
     *
     * <p>Lesson: mixing manual {@code {format}} injection AND {@code .entity(converter)}
     * causes the format instruction to appear twice, potentially confusing the model.
     */
    public List<String> getTopProgrammingLanguages(int count) {
        log.info(">>> [ListOutputConverter] count={}", count);

        ListOutputConverter converter = new ListOutputConverter(new DefaultConversionService());
        log.debug("ListOutputConverter format:\n{}", converter.getFormat());

        // No {format} in the user text — entity(converter) appends it automatically.
        return chatClient.prompt()
                .user(u -> u.text("Top {count} programming languages by popularity in 2024.")
                        .param("count", count))
                .call()
                .entity(converter);
    }

    /**
     * Another {@link ListOutputConverter} example — countries in a given continent.
     */
    public List<String> getCountriesInContinent(String continent) {
        log.info(">>> [ListOutputConverter] continent={}", continent);

        ListOutputConverter converter = new ListOutputConverter(new DefaultConversionService());

        return chatClient.prompt()
                .user(u -> u.text("List the sovereign countries in {continent}.")
                        .param("continent", continent))
                .call()
                .entity(converter);
    }
}
