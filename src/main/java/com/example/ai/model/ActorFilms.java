package com.example.ai.model;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;

/**
 * Demonstrates BeanOutputConverter with a simple record.
 * {@code @JsonPropertyOrder} controls the field order in the generated JSON schema,
 * which helps the LLM understand the expected structure.
 */
@JsonPropertyOrder({"actor", "movies"})
public record ActorFilms(String actor, List<String> movies) {
}
