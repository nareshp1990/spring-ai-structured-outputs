package com.example.ai.model;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

/**
 * Demonstrates BeanOutputConverter with a list of beans using ParameterizedTypeReference.
 * Each field maps directly to a JSON property the LLM must populate.
 */
@JsonPropertyOrder({"title", "author", "genre", "description", "yearPublished", "rating"})
public record BookRecommendation(
        String title,
        String author,
        String genre,
        String description,
        int yearPublished,
        double rating
) {
}
