package com.example.ai.model;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;

import java.util.List;

/**
 * Demonstrates BeanOutputConverter with a richer domain object
 * containing nested lists (ingredients, steps).
 */
@JsonPropertyOrder({"name", "description", "ingredients", "steps", "prepTimeMinutes", "servings"})
public record Recipe(
        String name,
        String description,
        List<String> ingredients,
        List<String> steps,
        int prepTimeMinutes,
        int servings
) {
}
