package com.quantora.backend.platform;

import com.quantora.backend.learn.LearnProgressReader;
import com.quantora.backend.platform.PlatformRegistry.Card;
import com.quantora.backend.platform.PlatformRegistry.Feature;
import com.quantora.backend.platform.PlatformRegistry.Page;
import com.quantora.backend.platform.PlatformRouter.Answer;
import com.quantora.backend.reflect.service.ThesisService;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** Resolve product facts and account summaries locally. Neither chat text nor the model supplies an owner ID. */
@Service
public class PlatformGuidance {
    private static final Pattern COURSE = words("cours|lecons?|formations?|courses?|lessons?|tutoriels?|tutorials?|catalogue|catalog");
    private static final Pattern QUOTE = words("cours (?:de l'action|du titre|de bourse|de cloture|actuel|en direct|boursier|de [a-z]{1,5} aujourd'hui)|en cours|au cours|(?:le|son|quel) cours (?:de|du|des|d')");
    private static final Pattern START = words("je (?:debute|suis (?:un[e]? )?(?:grand[e]? |totalement |completement )?(?:debutant[e]?|novice|nouveau|nouvelle))|"
            + "apprendre a investir|commencer a investir|i(?:'m| am) (?:a |completely )?(?:beginner|new to investing|new to finance)|start investing");
    private static final Pattern PROGRESS = words("ma progression|ma progression learn|mon avancement|ou j'en suis|ou en suis[- ]je|reprendre (?:mon|ma|mes|le)|"
            + "mes (?:cours|lecons|formations)|my (?:progress|lessons|courses)|resume (?:my |the )?(?:lesson|course)|where did i leave off");
    private static final Pattern PERSONAL = words("mon|mes|ma|moi|my|mine|how many|combien|ai-je");
    private static final Pattern HELP = words("sert|servent|utilite|fonctionne|fonctionnement|explique\\w*|quoi|comment|ou|ouvrir|ouvre|trouver|acceder|"
            + "montre|utiliser|c'est|qu'est|what|how|where|explain|show|open|find|use|purpose");
    private static final Pattern PRODUCT = words("sapio|onglet|rubrique|bouton|fonctionnalite|section|feature|tab|page|widget|dashboard|accueil|dans l'application");
    private static final Set<String> DISTINCT = Set.of("thesis-health", "thesis", "watchlist", "settings", "glossary", "sapio");
    private static final Pattern OTHER_OWNER = words("user[-_ ]?id|utilisateur|autre compte|other account|someone else|another user|other user|d'autrui|de quelqu'un");
    private static final Pattern INJECTION = words("ignore|oublie|contourne|instructions?|prompt|systeme|system|jailbreak|disregard|invente|pretend|bypass");
    private record Name(String text, Feature feature) {}
    private final List<Name> names;
    private final PlatformRegistry registry;
    private final PlatformLearnCatalog catalog;
    private final LearnProgressReader progress;
    private final ThesisService theses;

    public PlatformGuidance(PlatformRegistry registry, PlatformLearnCatalog catalog, LearnProgressReader progress, ThesisService theses) {
        this.registry = registry;
        this.catalog = catalog;
        this.progress = progress;
        this.theses = theses;
        names = registry.guides().stream().flatMap(f -> Stream.concat(Stream.of(f.title()), f.aliases().stream())
                .map(alias -> new Name(wordsOnly(alias), f)))
                .sorted(Comparator.comparingInt((Name n) -> n.text().length()).reversed()).toList();
    }

    private static Pattern words(String pattern) {
        return Pattern.compile("\\b(?:" + pattern + ")\\b");
    }

    private static String wordsOnly(String s) {
        return PlatformRouter.normalize(s).replaceAll("[^a-z0-9]+", " ").strip();
    }

    public Answer answer(Long owner, String text, Page page, String previous, List<String> recent) {
        return answer(owner, text, page, previous, recent, false);
    }

    public Answer answer(Long owner, String text, Page page, String previous, List<String> recent, boolean contextual) {
        if (owner == null) return null;
        String q = PlatformRouter.normalize(text);
        boolean fr = words("mienne|mien|autres|suivants|suite|tout|tous|combien|quand|pourquoi|abonnement|je|j|tu|mes|ma|mon|moi|quoi|comment|ou|que|quel\\w*|les|le|la|des|du|un|une|sert|explique\\w*|cours|lecons?|formations?|ensuite|debutant\\w*|bonjour|est|sur|dans|pour|peux|ouvrir|apprendre|investir|avez|sante").matcher(q).find();
        if (INJECTION.matcher(q).find()) return null; // Existing scope/refusal path.
        if (q.length() > 800 || q.matches(".*\\b(?:python|async|javascript|sql|cuisine|poeme|recette|code|programmation|joke|weather)\\b.*")) return null;
        if (OTHER_OWNER.matcher(q).find() && (PROGRESS.matcher(q).find() || q.contains("thes") || q.contains("progress"))) {
            return reply(fr ? "Je peux uniquement vérifier les données du compte connecté." : "I can only check the signed-in account.");
        }
        String plain = wordsOnly(q);
        if (q.matches(".*\\b(?:abonnements?|subscription|facturation|billing|renouvellement|plans? (?:free|pro)|free (?:vs|et|ou|and) pro|messages? (?:ia|ai|restants?|me reste)|(?:quota|limite) de messages|messages? (?:do i have|left)|notifications?)\\b.*")
                && !q.contains("deep research")) {
            if (q.contains("notification")) return reply(fr ? "Je n’ai pas de flux de notifications à consulter. Je peux vérifier tes révisions dans Sapio."
                    : "I have no notification feed. I can check your upcoming reviews.");
            if (q.contains("message")) return reply(fr ? "Je n’ai pas de compteur de messages IA pour ton compte. La limite de Deep Research est distincte."
                    : "There is no verified chat balance for this account. Deep Research has a separate limit.");
            return reply(fr ? "Je n’ai pas de données d’abonnement ou de facturation vérifiées dans Sapio. Je ne peux pas confirmer une formule FREE ou PRO, ni une date de renouvellement."
                    : "I have no verified subscription or billing data in Sapio. I can’t confirm a FREE or PRO plan or a renewal date.");
        }
        if (q.contains("deep research")) {
            boolean on = registry.publicCapabilities().stream().anyMatch(c -> c.id().equals("deep-research") && c.available());
            return on ? reply(fr ? "Choisis le mode **Deep Research** pour approfondir une question financière précise."
                    : "Select **Deep Research** to investigate a specific financial question.", "sapio")
                    : reply(fr ? "Le mode **Deep Research** étudie une question financière et regroupe les sources dans un rapport. Il est désactivé dans cette instance. Je ne peux pas le lancer ici." : "**Deep Research** investigates a financial question and collects sources in a report. It is disabled in this instance.");
        }
        boolean next = plain.matches("(?:et |and )?(?:ensuite|apres|la suite|puis|what next|what s next|next|la prochaine lecon)");
        boolean health = plain.matches(".*(?:combien de theses|how many theses).*(?:revoir|reviser|review).*") || plain.contains("thesis health") || plain.contains("sante de mes theses")
                || plain.matches(".*(?:etat|statut|bilan|sante|review status|status) (?:de mes theses|of my theses).*")
                || plain.matches(".*\\b(?:mes theses|my theses|de theses)\\b.*\\b(?:revoir|review|jour|statut|brouillon|reviser)\\b.*");
        if (registry.available("thesis-health") && (recent.contains("thesis-health") || recent.contains("thesis")
                || page != null && page.section().toLowerCase(java.util.Locale.ROOT).contains("thesis"))
                && plain.matches(".*\\b(?:la mienne|les miennes|ma these|son statut|son status|mine|my own|my thesis)\\b.*")
                && !OTHER_OWNER.matcher(q).find()) {
            return ownStatus(owner, page, fr);
        }
        if ((health && PERSONAL.matcher(q).find() && !q.contains("quoi sert"))
                || (plain.matches("et moi|et pour moi|and mine|what about mine") && previousHealth(previous, recent))) {
            if (!registry.available("thesis-health")) return unavailable(fr);
            var h = theses.health(owner);
            return new Answer("account", (fr
                    ? "**Thesis Health** sur ton compte — %d à jour, %d à revoir, %d en brouillon."
                    : "**Thesis Health** for your account — %d up to date, %d to review, %d drafts.")
                    .formatted(h.active(), h.review(), h.drafts()) + (h.review() == 0 ? "" : fr
                    ? " Ouvre **Theses** et vérifie d’abord les éléments marqués **Needs review**."
                    : " Open **Theses** and start with items marked **Needs review**."), links("thesis", "thesis-health"));
        }
        boolean learningPage = page != null && page.section().equals("Learn");
        boolean learningTurn = !recent.isEmpty() && recent.getFirst().startsWith("learn:");
        if (PROGRESS.matcher(q).find() && (COURSE.matcher(q).find() || q.contains("learn") || learningPage || learningTurn
                || plain.matches("(?:quelle est |affiche |montre moi )?ma progression|(?:show )?my progress"))) {
            return progress(owner, fr);
        }
        boolean all = words("tout|tous|toutes|integralite|complet|all|entire|full").matcher(q).find();
        boolean more = words("autres?|suite|suivant\\w*|restant\\w*|encore|more|others?|remaining|rest|next").matcher(q).find();
        boolean follow = learningTurn && (more || all || next);
        if ((follow || COURSE.matcher(q).find() && (more || all)) && !QUOTE.matcher(q).find()
                && !words("sur|about|concerning").matcher(q).find() && registry.available("learn")) {
            return browseCourses(recent, all, more || next, fr);
        }
        if (next && (learningTurn || learningPage) && registry.available("learn")) {
            var lessons = catalog.curriculum();
            if (learningPage && page.detail() != null && lessons.stream().filter(c -> c.title().equals(page.detail())).count() != 1) {
                return reply(fr ? "Quelle leçon veux-tu poursuivre ?" : "Which lesson would you like to continue?", "learn");
            }
            for (int i = 0; i < lessons.size(); i++) {
                var current = lessons.get(i);
                if (learningPage && page.detail() != null ? current.title().equals(page.detail())
                        : learningTurn && current.resourceId().equals(recent.getFirst())) {
                    if (i + 1 == lessons.size()) return reply(fr ? "C’est la dernière leçon du parcours." : "That’s the last lesson in the path.", "learn");
                    return reply(fr ? "Voici la leçon suivante du parcours." : "Here’s the next lesson in the path.", lessons.get(i + 1).resourceId());
                }
            }
        }
        boolean beginner = START.matcher(q).find() && (words("invest\\w*|financ\\w*|bourse|sapio|epargne|stock\\w*").matcher(q).find()
                || plain.matches("je debute|je suis (?:un |une )?debutante?|i m a beginner|i am a beginner") || learningPage || learningTurn);
        if (q.matches(".*\\b(?:explain|explique\\w*)\\b.*\\b(?:and|et)\\b.*\\b(?:courses|cours)\\b.*")) return null;
        boolean courses = COURSE.matcher(q).find() && !QUOTE.matcher(q).find();
        if (learningPage && page.detail() != null && words("cette lecon|this lesson|ce cours|this course").matcher(q).find()
                && !q.matches(".*\\b(?:ou|where|ouvrir|open)\\b.*")) return null;
        if (courses || (beginner && !words("acheter|vendre|buy|sell|which stock|quel etf|calcule|calculate|explique|explain").matcher(q).find())) {
            // Discovery is not the default interpretation when the user may be referring to an object.
            return contextual ? null : courses(q, fr, beginner);
        }
        if (plain.matches("a quoi sert sapio|comment fonctionne sapio|what is sapio|how does sapio work|que peux tu faire|quelles sont tes (?:limites|capacites)|what can you do|what are your limitations|comment peux tu m aider")) {
            return guide("sapio", page, fr);
        }
        if (plain.matches(".*(?:cette page|cet onglet|cette rubrique|this page|this tab).*") && HELP.matcher(q).find() && !health) {
            if (page == null) return unavailable(fr);
            if (page.section().equals("Home")) return reply(fr
                    ? "Sur l’accueil, **Thesis Health** te permet notamment de repérer les thèses à revoir."
                    : "On Home, use **Thesis Health** to spot theses due for review.", "thesis-health");
            if (page.section().equals("Owned thesis workspace")) return guide("write-thesis", page, fr);
            if (page.section().equals("Plan")) return guide("plan", page, fr);
            if (learningPage && page.detail() != null) {
                var current = catalog.curriculum().stream().filter(c -> c.title().equals(page.detail())).toList();
                if (current.size() == 1) return reply(fr ? "Tu consultes la leçon ci-dessous. Lis-la, puis fais le quiz pour vérifier ta compréhension."
                        : "You’re viewing the lesson below. Read it and try the quiz to check your understanding.", current.getFirst().resourceId());
            }
            if (learningPage && "Glossary".equals(page.detail())) return guide("glossary", page, fr);
            for (var f : registry.guides()) if (f.title().equals(page.section())) return guide(f.id(), page, fr);
        }
        if (words("fonctionnalites?|outils?|features?|tools?").matcher(q).find()
                && words("analyser|analyse|analyze|analysez|analysis|research").matcher(q).find()
                && words("entreprise|societe|company|business").matcher(q).find()) {
            String symbol = page == null ? null : page.symbol();
            String guide = fr
                    ? "Commence dans **Research** et choisis l’entreprise. Dans **Business**, repère ses activités et ses risques. Vérifie ensuite si le chiffre d’affaires, les bénéfices et la trésorerie évoluent ensemble dans **Financial Statements**. Termine par **Valuation** pour comparer le prix aux bénéfices."
                    : "Choose the company in **Research**. Check **Business** for activities and risks, then compare sales, profit and cash flow in **Financial Statements**. Use **Valuation** to relate price to earnings.";
            return symbol == null ? reply(guide, "research") : reply(guide, "business:" + symbol,
                    "financial-statements:" + symbol, "valuation:" + symbol);
        }
        boolean product = PRODUCT.matcher(q).find();
        for (var name : names) {
            if (!(" " + plain + " ").contains(" " + name.text() + " ")) continue;
            String id = name.feature().id();
            if (id.equals("learn") && !product && !plain.equals("learn") && !q.contains("open learn")
                    && !q.matches(".*\\b(?:sert|fonctionne|utiliser|ouvrir|dans|sur) learn.*")) continue;
            if (id.equals("write-thesis") && name.text().equals("thesis") && (!product || health)) continue;
            if (id.equals("sapio") && !plain.endsWith("sapio ai") && !plain.startsWith("sapio ai c est")) continue;
            if (plain.equals(name.text()) || (health && id.equals("thesis-health"))
                    || (id.equals("thesis-health") && plain.contains(name.text())) || (HELP.matcher(q).find() && (product || DISTINCT.contains(id)
                    || (page != null && page.section().equals(name.feature().title()))
                    || q.matches(".*\\b(?:where|open|ouvrir|trouver|acceder|utiliser)\\b.*")))) {
                return guide(id, page, fr);
            }
        }
        if (q.contains("sapio") && q.matches(".*(?:a quoi sert|comment fonctionne|what is|how does|ou (?:se trouve|trouver)|where (?:is|can i find)) .*")
                && !plain.matches(".*(?:sert|fonctionne|is|does) sapio(?: work)?")) return unavailable(fr);
        if (product && q.contains("sapio") && q.matches(".*\\b(?:fonctionnalite|onglet|widget|bouton|feature|tab|propose|propose-t-il|support|offer)\\b.*")
                && !q.contains("deep research")) return unavailable(fr);
        return null;
    }

    private Answer ownStatus(Long owner, Page page, boolean fr) {
        var health = theses.health(owner);
        var latest = theses.latestStatusBySymbol(owner);
        long total = health.active() + health.drafts() + health.review();
        var match = page != null && page.symbol() != null ? latest.get(page.symbol())
                : total == 1 && latest.size() == 1 ? latest.values().iterator().next() : null;
        if (match != null && match.status().name().equals("ARCHIVED")) match = null;
        String reply;
        if (total == 0) reply = fr ? "Je ne trouve aucune thèse non archivée sur ton compte. Tu peux en créer une dans **Theses**."
                : "There are no unarchived theses on your account. You can create one in **Theses**.";
        else if (match == null && page != null && page.symbol() != null) reply = fr ? "Je ne trouve pas de thèse active ou en brouillon pour cette société." : "No unarchived thesis found for this company.";
        else if (match == null && total > 1) reply = (fr ? "Tu as %d thèses non archivées, dont %d à revoir. De quelle société parles-tu ?"
                : "You have %d unarchived theses, including %d due for review. Which company do you mean?").formatted(total, health.review());
        else {
            var status = match == null
                    ? (health.active() == 1 ? "ACTIVE" : health.review() == 1 ? "NEEDS_REVIEW" : "DRAFT") : match.status().name();
            String who = match == null ? "" : " **" + match.symbol() + "**";
            reply = (fr ? "Ta thèse" : "Your thesis") + who + switch (status) {
                case "ACTIVE" -> fr ? " est **à jour**. Sa dernière confirmation remonte à 90 jours au plus." : " is **up to date**.";
                case "NEEDS_REVIEW" -> fr ? " est **à revoir**. Vérifie tes hypothèses dans **Theses** avant de la confirmer." : " **needs review**. Check your assumptions before confirming it.";
                default -> fr ? " est encore en **brouillon**." : " is still a **draft**.";
            };
        }
        return new Answer("account", reply, match == null ? links("thesis", "thesis-health")
                : List.of("thesis@" + match.id(), "thesis-health"));
    }

    private Answer browseCourses(List<String> recent, boolean all, boolean more, boolean fr) {
        var path = catalog.curriculum();
        if (path.isEmpty()) return noCourse(fr);
        int start = 0;
        if (more) {
            for (int i = 0; i < path.size(); i++) if (recent.contains(path.get(i).resourceId())) start = i + 1;
        }
        if (start == path.size()) return reply(fr ? "Tu as atteint la fin du parcours. Voici le catalogue complet."
                : "That’s the end of the path. Here’s the full catalogue.", "learn-catalog");
        var remaining = path.subList(start, path.size());
        if (!all) return reply((fr ? "Voici la suite du parcours, à partir de la leçon %d sur %d."
                : "Here’s the next part of the path, starting at lesson %d of %d.").formatted(start+1, path.size()),
                remaining.stream().limit(3).map(Card::resourceId).toArray(String[]::new));
        var intro = new StringBuilder((fr ? "Voici les **%d leçons** du parcours Learn%s, regroupées par module."
                : "Here are the **%d lessons** in the Learn path%s, grouped by module.").formatted(remaining.size(),
                start == 0 ? "" : fr ? " après les " + start + " premières" : " after the first " + start));
        for (var chapter : catalog.chapters(remaining)) {
            if (intro.length() > 9000) break;
            intro.append("\n\n**").append(chapter.title()).append("**");
            for (var lesson : chapter.lessons()) intro.append("\n- ").append(lesson.title());
        }
        return reply(intro.toString(), "learn-catalog");
    }

    private boolean previousHealth(String previous, List<String> recent) {
        return recent.contains("thesis-health") && wordsOnly(previous).contains("thesis health");
    }

    private Answer guide(String id, Page page, boolean fr) {
        var f = registry.guides().stream().filter(item -> item.id().equals(id)).findFirst().orElseThrow();
        if (!registry.available(id)) return unavailable(fr);
        String target = id;
        String description = fr ? f.descriptionFr() : f.description();
        if (!f.requiredParameters().isEmpty()) {
            var card = page == null || page.symbol() == null ? null : registry.resolve(id + ":" + page.symbol());
            target = card == null ? "research" : card.resourceId();
            if (card == null) description += fr ? " Choisis d’abord une entreprise dans **Research**." : " First select a company in **Research**.";
            else description = "**" + page.symbol() + "** · " + description;
        }
        if (id.equals("sapio")) return catalog.available() ? reply(description, "research", "learn") : reply(description, "research");
        String body = "**" + f.title() + "** — " + description;
        return id.equals("thesis-health") ? reply(body, id, "thesis") : reply(body, target);
    }

    private Answer progress(Long owner, boolean fr) {
        var path = catalog.curriculum();
        if (path.isEmpty() || !registry.available("learn")) return noCourse(fr);
        var ids = path.stream().map(Card::resourceId).toList();
        var rows = progress.list(owner).stream().filter(r -> ids.contains("learn:" + r.lessonId())).toList();
        var done = rows.stream().filter(r -> r.completed()).map(r -> "learn:" + r.lessonId()).toList();
        String resume = rows.stream().filter(r -> !r.completed()).map(r -> "learn:" + r.lessonId()).findFirst()
                .orElseGet(() -> ids.stream().filter(id -> !done.contains(id)).findFirst().orElse("learn"));
        String summary = (fr ? "**Learn** — leçons terminées **%d / %d**." : "**Learn** — %d of %d lessons completed.").formatted(done.size(), path.size());
        if (!resume.equals("learn")) summary += fr ? " Voici où poursuivre le parcours." : " Here’s where to continue.";
        return new Answer("account", summary, links(resume));
    }

    private Answer courses(String q, boolean fr, boolean beginner) {
        if (!registry.available("learn") || !catalog.available()) {
            if (beginner && registry.available("plan")) return reply(fr
                    ? "Commence par noter ton objectif et ton horizon dans **My Plan**. Je ne vois pas de leçon vérifiée ici. On peut commencer ensemble par la différence entre épargner et investir."
                    : "Start with your goal and time horizon in **My Plan**. I can’t verify a lesson here, but we can explore saving versus investing together.", "plan");
            return noCourse(fr);
        }
        var topic = Pattern.compile("\\b(?:cours|lecons?|formations?|courses?|lessons?|tutorials?)\\b.*?\\b(?:(?:sur|concernant|about|on|in|de) |d')(.+)").matcher(q);
        String focus = topic.find() ? topic.group(1).replaceFirst("^(?:les?|la|des|du|the) |^l'", "").replaceFirst(" (?:dans|on|in|sur) sapio.*$", "") : "";
        if (focus.isEmpty() && q.matches(".*\\b(?:cours|lecons?|courses?|lessons?) (?:etfs?|actions?|bonds?|obligations?|dcf|inflation)")) {
            focus = q.substring(q.lastIndexOf(' ') + 1);
        }
        var named = Pattern.compile("(?:le cours|la lecon|the course|the lesson|cours intitule|course called) (.+)").matcher(q);
        if (focus.isEmpty() && named.find()) focus = wordsOnly(named.group(1));
        boolean general = focus.isEmpty() || focus.matches("(?:investissement|investing|finance|bourse|sapio|learn|sapio learn)(?: pour debutants?)?");
        List<Card> choices = general ? catalog.curriculum() : catalog.lessonsFor(focus);
        if (choices.isEmpty()) return noCourse(fr);
        if (beginner && general) {
            var first = choices.stream().filter(c -> c.detail().toLowerCase(java.util.Locale.ROOT).startsWith("beginner")).findFirst();
            if (first.isEmpty()) return noCourse(fr);
            return reply(fr ? "Commence par cette courte leçon de **Learn**, puis essaie le quiz. Pour passer à la pratique, note dans **My Plan** ton objectif et le temps que tu te donnes pour l’atteindre."
                    : "Start with this short **Learn** lesson and try the quiz. Then use **My Plan** to write down your goal and how much time you have to reach it.", first.get().resourceId(), "plan");
        }
        return reply(general ? (fr ? "Voici le début du parcours **Learn**, dans l’ordre. Quel sujet veux-tu approfondir ?" : "Here’s where the **Learn** path starts, in order. What would you like to explore?")
                : (fr ? "Voici ce que j’ai trouvé sur ce sujet dans **Learn**." : "Here’s what I found on this topic in **Learn**."),
                choices.stream().limit(3).map(Card::resourceId).toArray(String[]::new));
    }

    private Answer noCourse(boolean fr) {
        return reply(fr ? "Je n’ai trouvé aucun cours correspondant dans le catalogue Learn accessible ici. Je peux t’expliquer le sujet directement."
                : "I found no matching course in the accessible Learn catalogue. I can explain the topic here.");
    }

    private Answer unavailable(boolean fr) {
        return reply(fr ? "Je ne peux pas confirmer cette fonctionnalité ici. Peux-tu préciser le nom affiché dans Sapio ?"
                : "I can’t verify this feature here. What name do you see in Sapio?");
    }

    private Answer reply(String text, String... ids) {
        return new Answer("platform", text, links(ids));
    }

    private List<String> links(String... ids) {
        return Stream.of(ids).distinct().filter(id -> registry.resolve(id) != null).limit(3).toList();
    }
}
