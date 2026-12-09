package com.quantora.backend.platform;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Component
public class PlatformRouter {
    private final PlatformRegistry registry;
    public record Answer(String category, String text, List<String> components) {}

    private static final Set<String> GREETINGS = Set.of("hi", "hello", "hey", "bonjour", "salut", "bonsoir", "coucou");
    private static final Set<String> IDENTITIES = Set.of("who are you", "what can you do", "qui es-tu", "qui es tu",
            "comment peux-tu m'aider", "comment peux tu m'aider", "que peux-tu faire");
    private static final Set<String> BEGINNER = Set.of("i want to learn about investing", "i am completely new to finance",
            "how do i learn to invest", "comment apprendre a investir", "je debute en finance", "je veux apprendre a investir");
    private static final Map<String, String> TARGETS = Map.ofEntries(
            Map.entry("the glossary", "glossary"), Map.entry("glossary", "glossary"), Map.entry("le glossaire", "glossary"),
            Map.entry("learn", "learn"), Map.entry("the courses", "learn"), Map.entry("les cours", "learn"),
            Map.entry("financial statements", "financial-statements"), Map.entry("les etats financiers", "financial-statements"),
            Map.entry("valuation", "valuation"), Map.entry("la valorisation", "valuation"), Map.entry("company details", "company"),
            Map.entry("research", "research"), Map.entry("la recherche", "research"),
            Map.entry("thesis builder", "thesis"), Map.entry("mes theses", "thesis"));
    private static final java.util.regex.Pattern NAVIGATION = java.util.regex.Pattern.compile(
            "^(?:where (?:can i (?:find|access)|do i find)|how (?:can|do) i (?:access|open)|ou (?:trouver|voir)|comment acceder (?:a|au|aux)) (.+)$");

    PlatformRouter(PlatformRegistry registry) {
        this.registry = registry;
    }

    public Answer route(String text, PlatformRegistry.Page page) {
        String value = normalize(text);
        if (value.length() > 160) return null;
        boolean french = value.matches("^(bonjour|salut|bonsoir|coucou|qui|que|quel|quelle|ou|comment|je|dois-je)\\b.*");
        if (GREETINGS.contains(value)) return answer("greeting", french ? "Bonjour ! Comment puis-je t’aider ?" : "Hi! How can I help?");
        if (IDENTITIES.contains(value)) return new Answer("identity", french
                ? "Je suis Sapio AI. Je peux expliquer des notions financières, faire des calculs et t’aider à te repérer dans Sapios."
                : "I’m Sapio AI. I can explain financial concepts, run calculations, and help you find your way around Sapios.",
                List.of("learn", "research"));
        if (BEGINNER.contains(value)) {
            var card = registry.beginner();
            return new Answer("education", french
                    ? "Commence par distinguer une action d’une obligation, puis découvre comment fonctionnent le rendement et le risque."
                    : "Start with what it means to own a share or lend through a bond. Then explore how returns and risk work.",
                    card == null ? List.of() : List.of(card.resourceId()));
        }
        if (value.matches("(?:should i (?:buy|sell|hold) [a-z0-9][a-z0-9 .&'-]{0,39}|which stock should i invest in|"
                + "give me the best portfolio allocation|quel etf dois-je acheter|dois-je (?:acheter|vendre|garder) [a-z0-9][a-z0-9 .&'-]{0,39})")
                && !value.matches(".*\\b(?:and|or|not|but|because|et|ou|pas|mais|si)\\b.*")) {
            return answer("non_advisory", french
                    ? "Je peux t’aider à analyser les résultats, la valorisation et les risques. La décision d’investir te revient."
                    : "I can help you analyze financial performance, valuation, and risks. The decision to invest is yours.");
        }
        var navigation = NAVIGATION.matcher(value);
        if (!navigation.matches()) return null;
        String id = TARGETS.get(navigation.group(1));
        if (id == null) return null;
        if (Set.of("company", "financial-statements", "valuation").contains(id)) {
            if (page == null || page.symbol() == null) {
                return new Answer("navigation", french ? "Ouvre d’abord une société depuis Research, puis choisis la rubrique voulue."
                        : "Find a company in Research first, then open the tab you need.", List.of("research"));
            }
            id += ":" + page.symbol();
        }
        if (id.equals("learn") && !registry.learningAvailable()) {
            return answer("navigation", french ? "Les cours ne sont pas disponibles ici pour le moment."
                    : "Lessons are not available here right now.");
        }
        var card = registry.resolve(id);
        if (card == null) return answer("navigation", french ? "Cette ressource n’est pas disponible pour le moment."
                : "That resource is currently unavailable.");
        return new Answer("navigation", (french ? "Voici l’accès à " : "You can open ") + (french && id.equals("glossary") ? "ton glossaire" : card.title()) + ".", List.of(id));
    }

    private static Answer answer(String category, String text) {
        return new Answer(category, text, List.of());
    }

    private static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replace('’', '\'').strip().replaceAll("[.!?]+$", "").strip()
                .replaceAll("\\s+", " ");
    }
}
