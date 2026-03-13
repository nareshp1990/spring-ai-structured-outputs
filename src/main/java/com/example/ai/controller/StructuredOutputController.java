package com.example.ai.controller;

import com.example.ai.model.ActorFilms;
import com.example.ai.model.BookRecommendation;
import com.example.ai.model.Recipe;
import com.example.ai.service.StructuredOutputService;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * REST API exposing all structured output converter examples.
 *
 * <p>Try the endpoints with curl or any HTTP client once the app is running on port 8080.
 *
 * <pre>
 * # BeanOutputConverter (implicit)
 * curl "http://localhost:8080/api/structured/actors/Tom%20Hanks/films"
 *
 * # BeanOutputConverter (explicit – shows format instructions in logs)
 * curl "http://localhost:8080/api/structured/actors/Tom%20Hanks/films/explicit"
 *
 * # BeanOutputConverter – List of beans
 * curl "http://localhost:8080/api/structured/books?genre=science+fiction&count=3"
 *
 * # BeanOutputConverter – nested object
 * curl "http://localhost:8080/api/structured/recipes/pasta%20carbonara"
 *
 * # MapOutputConverter
 * curl "http://localhost:8080/api/structured/countries/Japan/facts"
 *
 * # ListOutputConverter
 * curl "http://localhost:8080/api/structured/languages?count=10"
 * curl "http://localhost:8080/api/structured/continents/Europe/countries"
 * </pre>
 */
@RestController
@RequestMapping("/api/structured")
public class StructuredOutputController {

    private final StructuredOutputService service;

    public StructuredOutputController(StructuredOutputService service) {
        this.service = service;
    }

    // ── BeanOutputConverter – implicit ─────────────────────────────────────

    @GetMapping("/actors/{actor}/films")
    public ActorFilms getActorFilms(@PathVariable String actor) {
        return service.getActorFilms(actor);
    }

    // ── BeanOutputConverter – explicit (format injected into prompt) ────────

    @GetMapping("/actors/{actor}/films/explicit")
    public ActorFilms getActorFilmsExplicit(@PathVariable String actor) {
        return service.getActorFilmsExplicit(actor);
    }

    // ── BeanOutputConverter – List<Bean> via ParameterizedTypeReference ─────

    @GetMapping("/books")
    public List<BookRecommendation> getBooks(
            @RequestParam(defaultValue = "science fiction") String genre,
            @RequestParam(defaultValue = "5") int count) {
        return service.getBookRecommendations(genre, count);
    }

    // ── BeanOutputConverter – nested record (List<String> fields) ───────────

    @GetMapping("/recipes/{dish}")
    public Recipe getRecipe(@PathVariable String dish) {
        return service.getRecipe(dish);
    }

    // ── MapOutputConverter ──────────────────────────────────────────────────

    @GetMapping("/countries/{country}/facts")
    public Map<String, Object> getCountryFacts(@PathVariable String country) {
        return service.getCountryFacts(country);
    }

    // ── ListOutputConverter ─────────────────────────────────────────────────

    @GetMapping("/languages")
    public List<String> getTopLanguages(@RequestParam(defaultValue = "10") int count) {
        return service.getTopProgrammingLanguages(count);
    }

    @GetMapping("/continents/{continent}/countries")
    public List<String> getCountriesInContinent(@PathVariable String continent) {
        return service.getCountriesInContinent(continent);
    }
}
