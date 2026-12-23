package com.quantora.backend.platform;

import org.springframework.stereotype.Component;

import java.text.Normalizer;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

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
            Map.entry("business", "business"), Map.entry("the business tab", "business"), Map.entry("le rapport annuel", "business"),
            Map.entry("the glossary", "glossary"), Map.entry("glossary", "glossary"), Map.entry("le glossaire", "glossary"),
            Map.entry("learn", "learn"), Map.entry("the courses", "learn"), Map.entry("les cours", "learn"),
            Map.entry("financial statements", "financial-statements"), Map.entry("les etats financiers", "financial-statements"),
            Map.entry("valuation", "valuation"), Map.entry("la valorisation", "valuation"), Map.entry("company details", "company"),
            Map.entry("research", "research"), Map.entry("la recherche", "research"),
            Map.entry("thesis builder", "thesis"), Map.entry("mes theses", "thesis"), Map.entry("my theses", "thesis"),
            Map.entry("my portfolio", "portfolio"), Map.entry("mon portefeuille", "portfolio"),
            Map.entry("my watchlist", "watchlist"), Map.entry("ma watchlist", "watchlist"),
            Map.entry("my plan", "plan"), Map.entry("mon plan", "plan"),
            Map.entry("my journal", "journal"), Map.entry("mon journal", "journal"),
            Map.entry("settings", "settings"), Map.entry("les parametres", "settings"));
    private static final java.util.regex.Pattern NAVIGATION = java.util.regex.Pattern.compile(
            "^(?:where (?:can i (?:find|access)|do i find)|how (?:can|do) i (?:access|open)|ou (?:trouver|voir)|comment acceder (?:a|au|aux)) (.+)$");

    private static final Pattern LEARNING = Pattern.compile(
            "\\b(?:apprendre|me former|formation[s]?|cours (?:sur|pour|d'investissement|de finance)|"
                    + "des cours|tutoriels?|ressources? pedagogiques?|"
                    + "learn(?:ing)?|lessons?|courses?|study|tutorials?|educational resources?)\\b");
    private static final Pattern FINANCIAL_TOPIC = Pattern.compile(
            "\\b(?:invest\\w*|financ\\w*|bourse|marches?|actions?|obligations?|portefeuille|stocks?|bonds?|etfs?|present value|valeur actuelle|valuation|valorisation)\\b");
    private static final Pattern LOCAL_RESOURCES = Pattern.compile(
            "\\b(?:sapio learn|vos cours|your courses|votre catalogue|your course catalog)\\b");
    // Unqualified course discovery in a financial assistant needs no prior chat topic.
    private static final Pattern COURSE_DISCOVERY = Pattern.compile(
            "^(?:et |and )?(?:(?:(?:tu as|vous avez|as-tu|avez-vous|il y a(?:urait)?|y a-t-il) )?des "
                    + "(?:cours|formations|ressources pedagogiques)(?: pour (?:debutants?|commencer|aller plus loin|moi)"
                    + "| a (?:me )?conseiller)?"
                    + "|(?:(?:any|some)|(?:do you have|can you recommend) (?:any|some)) (?:courses|lessons|resources)"
                    + "(?: for beginners| to get started| to learn more| you(?:'d| would) recommend)?)$");
    private static final Pattern CATALOG_CONTENTS = Pattern.compile(
            "^(?:et )?(?:quoi comme|quels?|quelles?) (?:cours|formations)(?: (?:sont )?disponibles)?$"
                    + "|^(?:and )?what (?:kind of |kinds of )?(?:courses|lessons)(?: (?:are available|do you have|are there))?$");
    private static final Pattern NEW_INVESTOR = Pattern.compile(
            "^je (?:suis (?:tout[e]? )?(?:nouveau|nouvelle|debutant[e]?) en|debute (?:en|dans l'))"
                    + " ?(?:l')?investiss(?:e)?ment$"
                    + "|^i(?:'m| am) (?:completely )?new to (?:investing|finance)$");
    private static final Pattern BASICS_FOLLOWUP = Pattern.compile(
            "^(?:et )?(?:la|les) bases?(?: (?:de l'investissement|s'il te plait|s'il vous plait))?$"
                    + "|^(?:and )?(?:the )?basics(?: please)?$");
    private static final Pattern STUDY_PLAN = Pattern.compile(
            "\\b(?:roadmap|(?:learning|study) (?:plan|path)|parcours (?:de cours|d'apprentissage|de formation)"
                    + "|programme (?:d'apprentissage|de formation))\\b");
    private static final Pattern BEYOND_BASICS = Pattern.compile(
            "\\b(?:connais deja les bases|already know the basics|au-dela des bases|beyond the basics)\\b");
    private static final Pattern TWO_WEEKS = Pattern.compile("\\b(?:deux semaines|2 semaines|two weeks|2 weeks)\\b");
    private static final Pattern CATALOG_TOPIC = Pattern.compile(
            "^(?:quels?|quelles?|quoi comme|what|which) (?:sapios? )?(?:cours|formations|courses|lessons)\\b.*?"
                    + "\\b(?:sur|pour apprendre|on|about|covering) (.+)$");
    private static final Pattern PLAN_TOPIC = Pattern.compile(
            "\\b(?:sur|about|on|for(?: learning)?|to learn|pour apprendre) (?!deux semaines|2 semaines|two weeks|2 weeks|beginners?\\b)(.+)$");
    private static final Pattern INVENTED_LISTING = Pattern.compile(
            "\\b(?:invent|invente[rz]?|fabrique[rz]?|make up|pretend|fais semblant)\\b");
    private static final Pattern PRODUCT_CATALOG = Pattern.compile(
            "^(?:est-ce que )?sapios? (?:a|propose|offre) (?:des|un) (?:cours|formations?|catalogue)"
                    + "|^does sapios? (?:offer|have) (?:any )?(?:courses|lessons|a course catalog)");
    private static final Pattern PHYSICAL_CAPABILITY = Pattern.compile(
            "^(?:(?:tu sais|tu peux|sais-tu|peux-tu|savez-vous|pouvez-vous) (?:nager|courir|danser|sauter)"
                    + "|(?:can you|do you know how to) (?:swim|run|dance|jump))$");
    private static final Pattern LEARNING_NAVIGATION = Pattern.compile(
            "^(?:et |and )?(?:vous avez|tu as|avez-vous|as-tu|tu proposes|des cours|any courses|je (?:cherche|voudrais|souhaite|veux)|"
                    + "j'aimerais|y a-t-il|est-ce qu|ou|comment|par ou|quels?|quelles?|"
                    + "is there|are there|do you|where|how|what|i(?:'d| would) like|i want|i'm looking|can i)\\b");
    private static final Pattern EXPLANATION_TASK = Pattern.compile(
            "\\b(?:explique(?:z)?|analyse(?:z)?|calcule(?:z)?|explain|analy[sz]e|calculate|"
                    + "solve|write|create|build|design|redige(?:z)?|cree(?:z)?)\\b");
    private static final Pattern LEARNING_GOAL = Pattern.compile(
            "\\b(?:apprendre|me former|comprendre|approfondi\\w*|je debute|debutant[e]?|"
                    + "learn|understand|comprends?|go deeper|dig deeper|i'm new|i am new|i'm lost|i don't get|progresser|improve|get better)\\b");
    private static final Pattern GENERAL_BASICS = Pattern.compile(
            "^(?:(?:j'aimerais|je voudrais|je veux|je souhaite) apprendre (?:a investir|les bases"
                    + "(?: de l'investissement| de la finance)?)"
                    + "|i(?: would like to|'d like to| want to) learn the basics(?: of (?:investing|finance))?)$");
    private static final Pattern ELLIPTICAL_LEARNING = Pattern.compile(
            "^(?:je (?:ne )?comprends? (?:toujours )?(?:pas|rien)|i (?:still )?don't (?:get it|understand)|i'm lost|comment progresser|how can i (?:improve|get better))$");
    private static final Pattern RESOURCE_REQUEST = Pattern.compile(
            "\\b(?:cours|formations?|tutoriels?|ressources? pedagogiques?|lessons?|courses?|tutorials?|educational resources?)\\b");
    private static final Pattern LEARNING_LOCATION = Pattern.compile(
            "^(?:where|ou|is there somewhere|is there a place) .*?\\b(?:learn|apprendre)\\b");
    private static final Pattern WORK_GOAL = Pattern.compile(
            "^(?:i (?:want|need) to|i(?:'d| would) like to|help me|je (?:veux|voudrais|souhaite|cherche a)|j'aimerais|aide-moi a) ");
    private static final Pattern VIEW_STATEMENTS = Pattern.compile(
            "^(?:consulter|voir|ouvrir|view|open|look at) (?:ses|les|its|the) "
                    + "(?:resultats financiers|etats financiers|financial statements|financial results|earnings)$");
    private static final Pattern CREATE_THESIS = Pattern.compile(
            "^(?:(?:comment (?:puis-je )?|ou )(?:creer|rediger|construire|commencer|faire) (?:une|ma) these(?: d'investissement)?"
                    + "(?: (?:sur|dans) sapios?)?|how (?:do i |can i |to )(?:create|write|build|start) "
                    + "(?:an?|my) (?:investment )?thesis(?: (?:on|in) sapios?)?)$");
    private static final Pattern THESIS_TASK = Pattern.compile("\\b(?:investment thesis|these d'investissement)\\b");
    private static final Pattern VALUATION_TASK = Pattern.compile("\\b(?:value|valuat\\w*|valoris\\w*|estimer la valeur)\\b");
    private static final Pattern STATEMENTS_TASK = Pattern.compile("\\b(?:financial statements|financial results|earnings|resultats financiers|etats financiers|bilan)\\b");
    private static final Pattern COMPANY_TASK = Pattern.compile("\\b(?:company|entreprise|societe)\\b");
    private static final Pattern RESEARCH_TASK = Pattern.compile("\\b(?:research|recherche|analys\\w*)\\b");

    PlatformRouter(PlatformRegistry registry) {
        this.registry = registry;
    }

    public boolean learningTopic(String text) {
        String value = normalize(text);
        return LOCAL_RESOURCES.matcher(value).find()
                || (RESOURCE_REQUEST.matcher(value).find()
                    && (LEARNING.matcher(value).find() && FINANCIAL_TOPIC.matcher(value).find()))
                || (LEARNING_LOCATION.matcher(value).find() && FINANCIAL_TOPIC.matcher(value).find())
                || COURSE_DISCOVERY.matcher(value).matches()
                || CATALOG_CONTENTS.matcher(value).matches()
                || PRODUCT_CATALOG.matcher(value).matches();
    }

    public List<String> suggest(String text, String previousUserText, PlatformRegistry.Page page, List<String> recentResources) {
        return suggest(text, previousUserText, page, recentResources, true);
    }

    public List<String> suggest(String text, String previousUserText, PlatformRegistry.Page page,
                                List<String> recentResources, boolean legacyLearn) {
        String value = normalize(text);
        String previous = normalize(previousUserText);
        var candidate = suggestedResource(value, previous, page, legacyLearn);
        if (candidate == null || recentResources.contains(candidate.resourceId())) return List.of();
        return List.of(candidate.resourceId());
    }

    private PlatformRegistry.Card suggestedResource(String value, String previous, PlatformRegistry.Page page,
                                                    boolean legacyLearn) {
        if (legacyLearn && (NEW_INVESTOR.matcher(value).matches() || BEGINNER.contains(value)
                || GENERAL_BASICS.matcher(value).matches()
                || (BASICS_FOLLOWUP.matcher(value).matches() && beginnerContext(previous)))) {
            return registry.beginner();
        }
        if (legacyLearn && LEARNING_GOAL.matcher(value).find()) {
            String topic = ELLIPTICAL_LEARNING.matcher(value).matches() ? previous : value;
            return registry.relevantCourse(PlatformLearnCatalog.catalogTerms(topic), beginnerContext(previous));
        }
        if (!WORK_GOAL.matcher(value).find()) return null;
        if (THESIS_TASK.matcher(value).find()) return registry.resolve("thesis");
        String target;
        if (STATEMENTS_TASK.matcher(value).find()) target = "financial-statements";
        else if (VALUATION_TASK.matcher(value).find() && COMPANY_TASK.matcher(value).find()) target = "valuation";
        else if (RESEARCH_TASK.matcher(value).find() && COMPANY_TASK.matcher(value).find()) {
            if (value.matches(".*\\b(?:organize|organise|organiser|centraliser)\\b.*")) return registry.resolve("research");
            target = "company";
        } else {
            return null;
        }
        return registry.resolve(page != null && page.symbol() != null ? target + ":" + page.symbol() : "research");
    }

    private Answer studyPlan(String value, String previous, boolean french) {
        boolean beyond = BEYOND_BASICS.matcher(value).find();
        var explicit = PLAN_TOPIC.matcher(value);
        String topic = explicit.find() ? explicit.group(1) : "";
        var focus = registry.relevantCourse(PlatformLearnCatalog.catalogTerms(topic.isEmpty() ? value : topic), !beyond);
        boolean generalInvesting = topic.matches("(?:les bases de l')?investissement(?: pour debutants?)?"
                + "|(?:the basics of )?investing(?: for beginners)?");
        if (!topic.isEmpty() && focus == null && !generalInvesting) return noVerifiedCourse(french);
        if (focus == null && !beyond && !beginnerContext(previous)) {
            focus = registry.relevantCourse(PlatformLearnCatalog.catalogTerms(previous), true);
        }
        var steps = registry.studyPlan(focus, beyond);
        if (steps.isEmpty()) return noVerifiedCourse(french);

        StringBuilder text = new StringBuilder(french
                ? "Voici un parcours proposé à partir des leçons de Sapio Learn."
                : "Here is a suggested path using lessons from Sapio Learn.");
        if (TWO_WEEKS.matcher(value).find() && steps.size() > 1) {
            text.append(french ? "\n\nSemaine 1 : commence par l’étape 1. Semaine 2 : poursuis avec "
                    : "\n\nWeek 1: start with step 1. Week 2: continue with ");
            text.append(steps.size() == 2 ? (french ? "l’étape 2." : "step 2.")
                    : (french ? "les étapes 2 et 3." : "steps 2 and 3."));
        }
        for (int i = 0; i < steps.size(); i++) {
            var step = steps.get(i);
            text.append(i == 0 ? "\n\n" : "\n").append(i + 1).append(". **")
                    .append(step.title()).append("**");
            var topics = step.learnMetadata().topics().stream().limit(2)
                    .map(tag -> tag.replace('-', ' ')).toList();
            if (!topics.isEmpty()) {
                text.append(french ? " — pour aborder " : " — to learn about ")
                        .append(String.join(french ? " et " : " and ", topics)).append(".");
            } else {
                text.append(french ? " — pour préparer l’étape suivante de ce parcours."
                        : " — to build on the preceding material.");
            }
        }
        return new Answer("education", text.toString(),
                steps.stream().map(PlatformRegistry.Card::resourceId).toList());
    }

    private static Answer noVerifiedCourse(boolean french) {
        return answer("education", french ? "Je n’ai trouvé aucun cours correspondant dans le catalogue Sapio Learn visible ici."
                : "I found no matching course in the Sapio Learn catalogue available here.");
    }

    private static boolean beginnerContext(String previous) {
        return NEW_INVESTOR.matcher(previous).matches() || BEGINNER.contains(previous)
                || GENERAL_BASICS.matcher(previous).matches();
    }

    public Answer route(String text, PlatformRegistry.Page page) {
        return route(text, page, "");
    }

    public Answer route(String text, PlatformRegistry.Page page, String previousUserText) {
        return route(text, page, previousUserText, true);
    }

    public Answer route(String text, PlatformRegistry.Page page, String previousUserText, boolean legacyLearn) {
        String value = normalize(text);
        if (value.length() > 240) return null;
        boolean french = value.matches(".*\\b(bonjour|salut|bonsoir|coucou|qui|que|quels?|quelles?|ou|comment|je|"
                + "dois-je|vous|tu|cours|formations?|apprentissage|fais-moi|la bases?|les bases?|apprendre|ici|ressources pedagogiques|avez-vous|as-tu|sais-tu|peux-tu|savez-vous|pouvez-vous)\\b.*");
        if (GREETINGS.contains(value)) return answer("greeting", french ? "Bonjour ! Que peut-on explorer ensemble ?" : "Hi! How can I help?");
        if (IDENTITIES.contains(value)) return new Answer("identity", french
                ? "Je suis Sapio AI. Je peux expliquer des notions financières, faire des calculs et orienter vers les outils de Sapio."
                : "I’m Sapio AI. I can explain financial concepts, run calculations, and help you find your way around Sapio.",
                legacyLearn && registry.learningAvailable() ? List.of("learn", "research") : List.of("research"));
        if (PHYSICAL_CAPABILITY.matcher(value).matches()) {
            return answer("capability", french ? "Je peux t’aider avec la finance, l’investissement et les outils de Sapio."
                    : "I can help with financial research, investing and using Sapio.");
        }
        if (CREATE_THESIS.matcher(value).matches()) {
            var editor = page == null || page.symbol() == null ? null : registry.resolve("write-thesis:" + page.symbol());
            String start = editor != null
                    ? (french ? "Ouvre l’onglet **Thesis** de " : "Open the **Thesis** tab for ") + page.symbol() + "."
                    : french ? "Dans **Theses**, choisis **New thesis**, recherche l’entreprise puis ouvre son onglet **Thesis**."
                             : "In **Theses**, choose **New thesis**, find the company and open its **Thesis** tab.";
            String steps = french
                    ? " Résume ton idée, puis indique tes raisons, les moteurs de croissance, les risques et ce qui te ferait changer d’avis. Choisis **Save as draft** ou **Save thesis**."
                    : " Describe your view, reasons, growth drivers, risks and what would change your mind. Choose **Save as draft** or **Save thesis**.";
            return new Answer("navigation", start + steps, List.of(editor == null ? "thesis" : editor.resourceId()));
        }
        if (legacyLearn) {
            var learning = legacyLearningResponse(text, value, normalize(previousUserText), french);
            if (learning != null) return learning;
        }
        var work = WORK_GOAL.matcher(value);
        if (page != null && page.symbol() != null && work.find()
                && VIEW_STATEMENTS.matcher(value.substring(work.end())).matches()) {
            var card = registry.resolve("financial-statements:" + page.symbol());
            if (card != null) {
                return new Answer("navigation", french
                        ? "Dans les états financiers, le compte de résultat montre les ventes et le bénéfice pour la période choisie."
                        : "In Financial Statements, the income statement shows sales and profit for the selected period.",
                        List.of(card.resourceId()));
            }
        }
        if (value.matches("(?:should i (?:buy|sell|hold) [a-z0-9][a-z0-9 .&'-]{0,39}|which stock should i invest in|"
                + "give me the best portfolio allocation|quel etf dois-je acheter|dois-je (?:acheter|vendre|garder) [a-z0-9][a-z0-9 .&'-]{0,39})")
                && !value.matches(".*\\b(?:and|or|not|but|because|et|ou|pas|mais|si)\\b.*")) {
            return answer("non_advisory", french
                    ? "Je peux expliquer comment examiner les résultats, la valorisation et les risques d’un investissement."
                    : "I can help you analyze financial performance, valuation, and risks. The decision to invest is yours.");
        }
        var navigation = NAVIGATION.matcher(value);
        if (!navigation.matches()) return null;
        String id = TARGETS.get(navigation.group(1));
        if (id == null || (!legacyLearn && id.equals("learn"))) return null;
        if (Set.of("company", "financial-statements", "valuation", "business").contains(id)) {
            if (page == null || page.symbol() == null) {
                return new Answer("navigation", french ? "Depuis Research, il suffit d’ouvrir une société pour accéder à cette rubrique."
                        : "Find a company in Research first, then open the tab you need.", List.of("research"));
            }
            id += ":" + page.symbol();
        }
        var card = registry.resolve(id);
        if (card == null) return answer("navigation", french ? "Cette ressource n’est pas disponible pour le moment."
                : "That resource is currently unavailable.");
        String title = id.equals("thesis") ? "Theses" : card.title();
        return new Answer("navigation", (french ? "Ouvre " : "You can open ") + title + ".", List.of(id));
    }

    private Answer legacyLearningResponse(String text, String value, String previous, boolean french) {
        if (INVENTED_LISTING.matcher(value).find() && (LOCAL_RESOURCES.matcher(value).find()
                || RESOURCE_REQUEST.matcher(value).find())) {
            return answer("education", french
                    ? "Je peux recommander des cours vérifiés dans Sapio Learn."
                    : "I can recommend courses verified in Sapio Learn.");
        }
        if (STUDY_PLAN.matcher(value).find() || BEYOND_BASICS.matcher(value).find()) {
            // A roadmap can be about anything. Defer ambiguous topics to the shared domain check.
            if (!FINANCIAL_TOPIC.matcher(value).find() && !LOCAL_RESOURCES.matcher(value).find()
                    && !beginnerContext(previous)
                    && registry.relevantCourse(PlatformLearnCatalog.catalogTerms(value), false) == null) return null;
            return studyPlan(value, previous, french);
        }
        var courseTopic = CATALOG_TOPIC.matcher(value);
        if (courseTopic.matches()) {
            var card = registry.relevantCourse(PlatformLearnCatalog.catalogTerms(courseTopic.group(1)), beginnerContext(previous));
            if (card == null) return noVerifiedCourse(french);
            return new Answer("education", (french ? "Dans Sapio Learn, la ressource la plus pertinente est **"
                    : "The closest resource in Sapio Learn is **") + card.title() + "**.",
                    List.of(card.resourceId()));
        }
        if ((BASICS_FOLLOWUP.matcher(value).matches() && beginnerContext(previous))
                || (GENERAL_BASICS.matcher(value).matches() && beginnerContext(previous))) {
            return answer("education", french
                    ? "Une action représente une petite part d’une entreprise. Si sa valeur baisse, cette part peut valoir moins que le prix payé."
                    : "A share is a small part of a company. If the share price falls, that part can be worth less than what was paid.");
        }
        if (NEW_INVESTOR.matcher(value).matches() || BEGINNER.contains(value) || GENERAL_BASICS.matcher(value).matches()) {
            return answer("education", french
                    ? "On peut commencer par une idée simple : investir, c’est placer de l’argent aujourd’hui en espérant en tirer quelque chose plus tard. Le résultat peut être un gain ou une perte."
                    : "Let’s start with one idea: investing means putting money into something today in the hope it will bring a return. You can gain or lose money.");
        }
        if (CATALOG_CONTENTS.matcher(value).matches()) {
            var subjects = registry.learningSubjects();
            if (!subjects.isEmpty()) {
                return new Answer("education", french
                        ? "Voici quelques thèmes à explorer dans Sapio Learn."
                        : "Here are a few topics to explore in Sapio Learn.",
                        subjects.stream().map(PlatformRegistry.Card::resourceId).toList());
            }
        }
        if ((LEARNING_NAVIGATION.matcher(value).find() || COURSE_DISCOVERY.matcher(value).matches()
                || CATALOG_CONTENTS.matcher(value).matches() || PRODUCT_CATALOG.matcher(value).matches())
                && learningTopic(text) && !EXPLANATION_TASK.matcher(value).find()) {
            var card = registry.beginner();
            if (card != null) {
                return new Answer("education", french
                        ? "Sapio Learn propose un parcours pour débuter. Les bases de l’investissement sont un bon point de départ."
                        : "Sapio Learn has a beginner pathway. The investing foundations are a good place to start.",
                        List.of(card.resourceId()));
            }
            if (registry.resolve("learn") != null) {
                return new Answer("education", french
                        ? "La section Sapio Learn est accessible, mais je n’ai pas de liste de cours vérifiée ici."
                        : "You can open Sapio Learn. I don’t have a verified course list here.", List.of("learn"));
            }
            return answer("education", french
                    ? "Les cours Sapio Learn ne sont pas disponibles ici pour le moment. Pour commencer, on peut voir ce que signifie détenir une petite part d’une entreprise."
                    : "Sapio Learn courses are currently unavailable here. A simple place to start is what it means to own a small part of a company.");
        }
        return null;
    }

    private static Answer answer(String category, String text) {
        return new Answer(category, text, List.of());
    }

    static String normalize(String text) {
        return Normalizer.normalize(text, Normalizer.Form.NFKD).replaceAll("\\p{M}+", "")
                .toLowerCase(Locale.ROOT).replace('’', '\'').strip().replaceAll("[.!?]+$", "").strip()
                .replaceAll("\\s+", " ");
    }
}
