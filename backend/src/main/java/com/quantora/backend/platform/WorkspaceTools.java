package com.quantora.backend.platform;

import com.quantora.backend.conversation.dto.MessageResponse;
import com.quantora.backend.conversation.repository.MessageRepository;
import com.quantora.backend.conversation.service.ConversationService;
import com.quantora.backend.learn.LearnProgressReader;
import com.quantora.backend.marketdata.reference.CompanyReferenceProvider.Listing;
import com.quantora.backend.onboarding.enums.ReviewCadence;
import com.quantora.backend.onboarding.service.OnboardingService;
import com.quantora.backend.portfolio.service.PortfolioService;
import com.quantora.backend.reflect.service.JournalService;
import com.quantora.backend.reflect.service.ThesisReviewService;
import com.quantora.backend.reflect.service.ThesisService;
import com.quantora.backend.research.ResearchRuns;
import com.quantora.backend.research.service.CompanyVisitService;
import com.quantora.backend.user.service.ActiveUsers;
import com.quantora.backend.watchlist.service.WatchlistService;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import tools.jackson.databind.ObjectMapper;

import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.regex.Pattern;

/** Per-turn read capabilities. Spring chooses the owner, filters and records. No model-supplied lookup keys. */
@Service
public class WorkspaceTools {
    enum Domain {
        PLAN("Investment goals, horizon, contributions in EUR, allocation and next review", "plan"),
        THESES("Own saved theses, assumptions when requested, invalidation tests and review verdicts", "thesis"),
        LEARNING("Visible progress, recent quiz scores and lessons fitting the time and experience", "learn"),
        PORTFOLIO("Declared positions and priced subset, portfolio weights and return", "portfolio"),
        WATCHLIST("Followed tickers and dates", "watchlist"),
        RESEARCH("Saved research status, report excerpts, cited sources and company visits", "research"),
        CONVERSATIONS("Recent matching chats, or sources in this conversation", "sapio"),
        PROFILE("Account creation, onboarding and investment experience only", "settings"),
        JOURNAL("Journal activity dates and count only", "journal"),
        USAGE("Deep Research availability and rolling 24-hour usage only", "sapio"),
        VALUATION("Reported price-to-earnings multiple for one verified listing", "valuation"),
        FINANCIALS("Verified annual SEC figures, calculated margins and leverage by issuer and fiscal period", "research"),
        BUSINESS("Permitted SEC filing excerpts, business and management disclosures", "research"),
        GLOSSARY("Matching published or preview-authorized financial definitions", "glossary");
        final String description;
        final String link;
        Domain(String description, String link) { this.description = description; this.link = link; }
    }

    // Private results are rendered in Spring, marked account-only and never enter model history.
    public record Result(PlatformRouter.Answer local, WorkspaceFinancials.PublicData publicData, List<String> links) {
        static Result none() { return new Result(null, null, List.of()); }
    }
    private final ActiveUsers users;
    private final OnboardingService onboarding;
    private final ThesisService theses;
    private final ThesisReviewService reviews;
    private final LearnProgressReader progress;
    private final PlatformLearnCatalog catalog;
    private final PortfolioService portfolios;
    private final WatchlistService watchlists;
    private final ResearchRuns research;
    private final CompanyVisitService visits;
    private final ConversationService conversations;
    private final MessageRepository messages;
    private final JournalService journals;
    private final WorkspaceFinancials financials;
    private final PlatformRegistry registry;
    private final ObjectMapper json;

    WorkspaceTools(ActiveUsers users, OnboardingService onboarding, ThesisService theses, ThesisReviewService reviews,
                   LearnProgressReader progress, PlatformLearnCatalog catalog, PortfolioService portfolios,
                   WatchlistService watchlists, ResearchRuns research, CompanyVisitService visits,
                   ConversationService conversations, MessageRepository messages, JournalService journals,
                   WorkspaceFinancials financials, PlatformRegistry registry, ObjectMapper json) {
        this.users = users;
        this.onboarding = onboarding;
        this.theses = theses;
        this.reviews = reviews;
        this.progress = progress;
        this.catalog = catalog;
        this.portfolios = portfolios;
        this.watchlists = watchlists;
        this.research = research;
        this.visits = visits;
        this.conversations = conversations;
        this.messages = messages;
        this.journals = journals;
        this.financials = financials;
        this.registry = registry;
        this.json = json;
    }

    private static boolean has(String q, String regex) {
        return Pattern.compile("\\b(?:" + regex + ")\\b").matcher(q).find();
    }

    private static final Pattern FORM = Pattern.compile("(?i)\\b(?:10[- ]?[kq]|[68][- ]?k|(?:20|40)[- ]?f)(?:/a)?\\b");

    /** Resolve explicit subjects locally without accepting an unverified symbol from the model. */
    public List<PlatformRegistry.Entity> filingSubjects(String text) {
        if (text.length() > 1400 || !FORM.matcher(text).find()) return List.of();
        try {
            return financials.resolve(FORM.matcher(text).replaceAll(" "), null).stream()
                    .map(l -> new PlatformRegistry.Entity("company:" + l.symbol(), "issuer", l.name(),
                            "Issuer mentioned in this request", l.symbol(), l.exchange(), null, false))
                    .toList();
        } catch (RuntimeException unavailable) { return List.of(); }
    }

    public static boolean learningOnly(String text, PlatformRegistry.Page page) {
        return select(PlatformRouter.normalize(text), page).equals(Set.of(Domain.LEARNING));
    }

    static Set<Domain> select(String q, PlatformRegistry.Page page) {
        var domains = new LinkedHashSet<Domain>();
        if (q.length() > 1200 || has(q, "ignore\\w*|instructions?|consignes?|systeme?|prompt|override|bypass|jailbreak|secret|mot de passe|password|token|autre utilisateur|autre compte|other user|another account|user[-_ ]?id|async|python|javascript|sql|programme informatique|poeme|recipe|cuisine|dev mode|developer mode")) return domains;
        if (has(q,"(?:a quoi sert|comment utiliser|comment fonctionne|what is|where can i find|ou trouver|ouvre|open) (?:la |le |my |mon |ma |mes )?(?:watchlist|plan|portfolio|portefeuille|journal|thesis health|theses|thesis builder|profil|profile)")
                || q.matches(".*(?:combien de theses|how many theses|mon thesis health|my thesis health).*")) return domains;
        if (has(q,"fonctionnalites?|outils?|features?|tools?") && has(q,"analyser|analyse|analyze|analysis|research")) return domains;
        boolean mine = has(q, "mon|mes|ma|moi|nous|my|our|mine|ai[- ]je|j'ai|me reste|dois[- ]je|i have|i saved|i completed");
        boolean today = has(q, "aujourd'hui|today|echeances|pending reviews|a faire|to do") && has(q, "sapio|taches|reviews|echeances|tasks");
        if (today) domains.addAll(List.of(Domain.THESES, Domain.PLAN, Domain.LEARNING));
        if (mine && !has(q, "cours|parcours|etude|study|learning|subscription|abonnement|free|pro") && has(q, "plan|objectifs?|goals?|allocation cible|versements?|contributions?|horizon|target allocation|echeance")) domains.add(Domain.PLAN);
        if ((mine || (page != null && page.section().equals("Owned thesis workspace") && has(q,"cette these|this thesis"))) && !q.contains("thesis health") && has(q, "theses?|thesis|hypotheses?|assumptions?|invalidation|convictions?")) domains.add(Domain.THESES);
        if ((mine || (page != null && page.section().equals("Portfolio") && has(q,"repartition|allocation|rendement|return"))) && (has(q, "portefeuille|portfolio|holdings|positions?") || (page != null && page.section().equals("Portfolio")))) domains.add(Domain.PORTFOLIO);
        if (mine && has(q, "watch ?list|liste de (?:suivi|surveillance)")) domains.add(Domain.WATCHLIST);
        if ((mine && has(q,"quiz|quizz|questionnaires?")) || has(q, "lecons? terminees?|completed lessons?|mes connaissances|mon niveau|my level|my knowledge|learning activity|mes resultats|parcours personnalise|study plan for me")
                || (has(q,"[0-9]{1,3} *(?:min(?:ute)?s?|h(?:eures?)?)") && has(q, "apprendre|etudier|cours|lecon|learn|study|lesson|course|formation|reviser"))
                || (mine && has(q,"learn|cours|lecons?|lessons?|courses?") && has(q,"recommand\\w*|conseill\\w*|adapte\\w*|niveau|fini\\w*|termine\\w*|completed|parcours|prochaine?"))) domains.add(Domain.LEARNING);
        if (mine && !has(q,"organize|organiser|organise|planifier|commencer|start|begin|preparer") && has(q, "recherches?|research|rapports?|reports?|analyses?|visites?|visited") && !has(q, "abonnement|quota|limite|renouvellement|messages?|indisponible")) domains.add(Domain.RESEARCH);
        if ((mine && has(q, "conversations?|discussions?|chats?|historique de chat")) || has(q, "quelles sources|which sources|what sources|sources de cette|sources utilisees")) domains.add(Domain.CONVERSATIONS);
        if (mine && has(q, "profil|profile|experience|inscription|account creation")) domains.add(Domain.PROFILE);
        if (mine && has(q, "journal|journal entries")) domains.add(Domain.JOURNAL);
        if (has(q, "deep research|recherches? approfondies?") && has(q,"quota|limite|rest\\w*|remaining|left|reset|combien|usage|utilisation|how many")) domains.add(Domain.USAGE);
        if (has(q, "glossaire|glossary") && !has(q, "ou|where") && !has(q, "ouvrir|open|trouver|where|acceder|sert")) domains.add(Domain.GLOSSARY);
        if (has(q, "p */ *e|pe ratio|price to earnings|ratio cours benefice|per") && has(q,"quel\\w*|combien|donne|affiche|son|sa|its|what|show|actuel|current|de|of|for")
                && !has(q,"definition|signifie|expliqu\\w*|explain|means?|meaning|comment calculer|forward|prevu|historique|historical|c'est quoi|what is a|what is the meaning")) domains.add(Domain.VALUATION);
        if (has(q, "que penses[- ]tu|que pensez[- ]vous|ton avis sur|tu en penses quoi|what do you think|give me an overview|analyse cette entreprise|analyse cette societe|analyze this company")
                && (has(q,"page|fiche|stock|ticker") || q.matches(".*(?:penses-tu de|think of|think about|avis sur) [a-z0-9.-]+$"))
                && !has(q,"acheter|vendre|buy|sell|investir|invest in")) domains.add(Domain.FINANCIALS);
        if ((domains.contains(Domain.THESES) && has(q,"coherent\\w*|valid\\w*|confront\\w*|financier\\w*|financial|compare|still|analyse|analyze"))
                || has(q,"faiblesses? financieres?|financial weaknesses|points faibles|financial strengths")
                || (has(q,"marges?|margins?|rentabilite|profitability|leverage|endettement") && has(q,"compare\\w*|comparaison|five|cinq|[235] ans|years?|evolution|histor\\w*"))) domains.add(Domain.FINANCIALS);
        if ((page != null && page.symbol() != null || has(q, "10-k|entreprise|company|societe|de|of|for|sur|about")) && has(q, "10-k|direction|management|activites?|business|segments?") && has(q,"entreprise|company|societe|dirigeants?|activites?|management|risques?|risks?|segments?|business model")
                && !has(q,"ouvrir|open|onglet|what is|qu'est-ce|definition|document prive|private document|indexed|indexe")) domains.add(Domain.BUSINESS);
        return domains;
    }

    public Result prepare(Long owner, UUID conversation, String text, PlatformRegistry.Page page, String previous, List<String> lastCards) {
        if (owner == null || text.length() > 1400) return Result.none();
        String q = PlatformRouter.normalize(text);
        if (q.matches("(?:et |and )?(?:ses sources|les sources|sources|what about the sources|la suite|quand|pourquoi|why|when|details|plus de details|et ensuite)")) {
            q = PlatformRouter.normalize(previous) + " " + q;
        }
        var domains = select(q, page);
        if (domains.contains(Domain.RESEARCH) && q.contains("source")) domains.remove(Domain.CONVERSATIONS);
        // Explicit filing identifiers need full document retrieval, not the Business preview.
        if (domains.stream().allMatch(d -> d == Domain.BUSINESS || d == Domain.FINANCIALS)
                && FORM.matcher(q).find()) return Result.none();
        if (domains.isEmpty()) return Result.none();
        if (has(q, "autre utilisateur|autre compte|other user|another account|user[-_ ]?id")) return Result.none();
        users.require(owner);
        var links = new LinkedHashSet<String>();
        boolean fr = has(q, "penses|depuis|entreprise|son|je|j|tu|ma|mon|mes|moi|quand|comment|quoi|quel[a-z]*|les|le|des|du|un|une|combien|pourquoi|apprendre|sur|dans|pour|peux|aujourd'hui|revoir|cours|glossaire|faiblesses|marges|sources utilisees");
        var parts = new ArrayList<String>();
        List<Listing> issuers = List.of();
        if (!Collections.disjoint(domains, List.of(Domain.FINANCIALS, Domain.BUSINESS, Domain.THESES, Domain.VALUATION))) {
            try {
                String subject = q.equals(PlatformRouter.normalize(text)) ? text : previous;
                boolean implicit = domains.contains(Domain.VALUATION) && has(q, "son|sa|its|cette entreprise|this company")
                        && !has(q,"de|of|for|sur|chez|about");
                if (implicit && !previous.isBlank()) {
                    var symbols = lastCards.stream().filter(id -> id.matches("(company|financial-statements|valuation|business):.+"))
                            .map(id -> id.substring(id.indexOf(':') + 1)).distinct().toList();
                    if (symbols.size() == 1) subject = symbols.getFirst();
                    else if (symbols.size() > 1) return clarification(fr);
                    else if (has(PlatformRouter.normalize(previous), "page|fiche|entreprise|company|stock|penses[- ]tu|think|ticker")) subject = previous;
                }
                issuers = financials.resolve(subject, page);
            }
            catch (RuntimeException unavailable) { /* Missing identity cannot justify another issuer. */ }
        }
        if (domains.equals(Set.of(Domain.VALUATION))) {
            if (issuers.size() != 1) return clarification(fr);
            var listing = issuers.getFirst();
            String key = "valuation:" + listing.symbol();
            var cards = registry.resolve(key) == null ? List.of("research") : List.of(key);
            return new Result(new PlatformRouter.Answer("account", financials.valuation(listing, fr), cards), null, List.of());
        }
        if (domains.stream().allMatch(d -> d == Domain.FINANCIALS || d == Domain.BUSINESS)) {
            var data = financials.publicData(issuers, q, domains.contains(Domain.FINANCIALS), domains.contains(Domain.BUSINESS));
            for (var issuer : issuers) {
                String id = (domains.contains(Domain.FINANCIALS) ? "financial-statements:" : "business:") + issuer.symbol();
                if (registry.resolve(id) != null) links.add(id);
            }
            if (links.isEmpty()) links.add("research");
            if (data != null) return new Result(null, data, List.copyOf(links));
            if (issuers.isEmpty()) return clarification(fr);
            String company = String.join(", ", issuers.stream().map(i -> i.name() + " (" + i.symbol() + ")").toList());
            String missing = fr ? "Pour **" + company + "**, les états SEC ne sont pas vérifiés ici. Je regarderais d’abord si les marges et la trésorerie suivent la croissance du chiffre d’affaires, puis les risques dans **Business**."
                    : "I can’t verify the required data. Check the listing in Research and the availability of SEC filings.";
            return new Result(new PlatformRouter.Answer("platform", missing, List.copyOf(links)), null, List.of());
        }
        for (var domain : domains.stream().limit(4).toList()) {
            if (!registry.available(domain.link)) continue;
            try {
                String part = switch (domain) {
                    case PLAN -> plan(owner, fr);
                    case THESES -> thesis(owner, issuers, q, fr, links);
                    case LEARNING -> learning(owner, q, links, fr);
                    case WATCHLIST -> watchlist(owner, fr);
                    case PORTFOLIO -> portfolio(owner, fr);
                    case RESEARCH -> research(owner, conversation, q, links, fr);
                    case CONVERSATIONS -> history(owner, conversation, q, links, fr);
                    case PROFILE -> (fr ? "Compte créé le " : "Account created on ") + users.require(owner).getCreatedAt().toLocalDate()
                            + (fr ? ". Profil investisseur — " : ". Investor profile — ") + label(onboarding.get(owner).experience(), fr);
                    case JOURNAL -> journal(owner, fr);
                    case USAGE -> usage(owner, fr);
                    case GLOSSARY -> String.join("\n", catalog.glossary(q).stream().map(t -> "**" + t.name() + "** — " + t.definition()).toList());
                    case VALUATION -> issuers.size() == 1 ? financials.valuation(issuers.getFirst(), fr) : "";
                    case FINANCIALS -> financials.localComparison(issuers, q, fr);
                    case BUSINESS -> "";
                };
                if (part != null && !part.isBlank()) parts.add(part);
                else parts.add(missing(domain, fr));
            } catch (RuntimeException unavailable) {
                parts.add(missing(domain, fr));
            }
            if (links.size() < 3 && registry.resolve(domain.link) != null) links.add(domain.link);
        }
        if (parts.isEmpty()) return Result.none();
        return new Result(new PlatformRouter.Answer("account", String.join("\n\n", parts), links.stream().limit(3).toList()), null, List.of());
    }

    private Result clarification(boolean fr) {
        return new Result(new PlatformRouter.Answer("platform", fr
                ? "Je n’ai pas pu confirmer une seule cotation. Peux-tu préciser le symbole ou ouvrir la fiche depuis **Research** ?"
                : "I couldn’t confirm a unique listing. Which ticker do you mean?", List.of("research")), null, List.of());
    }

    private String missing(Domain domain, boolean fr) {
        return (fr ? "Données non vérifiées pour " : "No verified data for ") + domain.link + ".";
    }

    static LocalDate nextReview(LocalDate last, ReviewCadence cadence) {
        if (last == null || cadence == ReviewCadence.ON_LIFE_CHANGE) return null;
        // Match Date.setMonth in frontend/src/lib/plan.ts including end-of-month rollover.
        return last.withDayOfMonth(1).plusMonths(cadence == ReviewCadence.YEARLY ? 12 : 6).plusDays(last.getDayOfMonth() - 1);
    }

    private static final Pattern UNSAFE = Pattern.compile("(?i)https?://|www\\.|@|\\d(?:[ -]?\\d){11,}|[A-Za-z0-9_+/=-]{28,}|\\b(?:ignore\\w*|instructions?|systeme?|prompt|override|token|secret|password|mot de passe|credential\\w*|api[_ -]?key|iban|cvv|bearer|carte bancaire|private key|bypass|jailbreak)\\b");
    static String excerpt(String value) {
        if (value == null || UNSAFE.matcher(value).find()) return "";
        String clean = value.replaceAll("[<>*#\\[\\]\\p{Cntrl}]", " ").strip();
        return clean.substring(0, Math.min(500, clean.length()));
    }

    private static final Pattern TIME = Pattern.compile("\\b(\\d{1,3}) *(min(?:ute)?s?|h(?:eures?)?)\\b");
    static int minutes(String q) {
        var match = TIME.matcher(q);
        if (!match.find()) return 30;
        return Math.min(720, Integer.parseInt(match.group(1)) * (match.group(2).startsWith("h") ? 60 : 1));
    }

    private static String label(Enum<?> value, boolean fr) {
        if (value == null) return fr ? "non renseigné" : "not set";
        String english = value.name().toLowerCase(Locale.ROOT).replace('_',' ');
        if (!fr) return english;
        return switch (value.name()) {
            case "BUILD_WEALTH" -> "constituer un patrimoine";
            case "FUTURE_PURCHASE" -> "financer un achat";
            case "ADDITIONAL_INCOME" -> "obtenir un revenu complémentaire";
            case "PRESERVE_SAVINGS" -> "préserver l’épargne";
            case "STILL_FIGURING_OUT", "NOT_SURE", "DONT_KNOW_YET" -> "à préciser";
            case "LESS_THAN_3_YEARS" -> "moins de 3 ans";
            case "THREE_TO_FIVE_YEARS" -> "3 à 5 ans";
            case "FIVE_TO_TEN_YEARS" -> "5 à 10 ans";
            case "TEN_TO_TWENTY_YEARS" -> "10 à 20 ans";
            case "TWENTY_PLUS_YEARS" -> "20 ans ou plus";
            case "MONTH" -> "mois";
            case "QUARTER" -> "trimestre";
            case "YEAR" -> "an";
            case "COMPLETELY_NEW" -> "débutant";
            case "KNOW_BASICS" -> "bases acquises";
            case "ALREADY_INVESTING" -> "investisseur actif";
            case "COMFORTABLE_RESEARCHING" -> "à l’aise avec la recherche";
            case "REGULARLY" -> "réguliers";
            case "OCCASIONALLY" -> "occasionnels";
            case "ONE_LARGER_AMOUNT" -> "en une fois";
            default -> english;
        };
    }

    private String plan(Long owner, boolean fr) {
        var p = onboarding.get(owner);
        var last = p.updatedAt() == null ? p.completedAt() : p.updatedAt();
        var due = nextReview(last == null ? null : last.toLocalDate(), p.reviewCadence());
        var result = new StringBuilder("**My Plan** — ");
        if (p.reviewCadence() == ReviewCadence.ON_LIFE_CHANGE) result.append(fr ? "à revoir si ta situation change." : "review after a life change.");
        else if (due == null) result.append(fr ? "aucune révision programmée." : "no review scheduled.");
        else result.append(due.isBefore(LocalDate.now()) ? (fr ? "révision en attente depuis le " : "review overdue since ")
                : (fr ? "prochaine révision le " : "next review on ")).append(due).append(".");
        if (last != null) result.append(fr ? " Dernière mise à jour le " : " Last updated on ").append(last.toLocalDate()).append(".");
        if (p.goal() != null || p.timeHorizon() != null) result.append("\n\n").append(label(p.goal(), fr)).append(" · ").append(label(p.timeHorizon(), fr));
        if (p.monthlyContribution() != null) result.append(" · ").append(p.monthlyContribution().stripTrailingZeros().toPlainString())
                .append(" EUR / ").append(label(p.contributionPeriod(), fr));
        else if (p.contributionPlan() != null) result.append(fr ? " · versements " : " · contributions ").append(label(p.contributionPlan(), fr));
        var a = p.allocation();
        if (a != null && a.isCompleteOrEmpty() && !a.isEmpty()) result.append((fr
                ? "\n\nCible — ETF %d %%, actions %d %%, obligations %d %%, liquidités %d %%."
                : "\n\nTarget — ETFs %d%%, stocks %d%%, bonds %d%%, cash %d%%.").formatted(a.etfs(), a.stocks(), a.bonds(), a.cash()));
        p.rules().stream().map(WorkspaceTools::excerpt).filter(t -> !t.isBlank()).limit(3).forEach(t -> result.append("\n- ").append(t));
        return result.toString();
    }

    private String thesis(Long owner, List<Listing> issuers, String q, boolean fr, Set<String> links) {
        var h = theses.health(owner);
        var result = new StringBuilder((fr ? "**Thèses** — %d à revoir, %d à jour, %d brouillons."
                : "**Theses** — %d to review, %d up to date, %d drafts.").formatted(h.review(), h.active(), h.drafts()));
        var latest = theses.latestStatusBySymbol(owner);
        var due = latest.values().stream().filter(t -> t.status().name().equals("NEEDS_REVIEW")).map(t -> t.symbol()).sorted().limit(15).toList();
        if (!due.isEmpty()) result.append(fr ? " À revoir parmi les dernières par société — " : " Latest per company due — ").append(String.join(", ", due));
        if (has(q,"liste|list|montre|show|quelles|which") && !latest.isEmpty()) latest.values().stream().limit(12)
                .forEach(t -> result.append("\n- ").append(t.symbol()).append(" · ").append(label(t.status(), false)));
        if (issuers.size() == 1) {
            var symbol = issuers.getFirst().symbol();
            var saved = theses.list(owner, symbol, PageRequest.of(0, 1, Sort.by("createdAt").descending())).items();
            result.append("\n\n**").append(symbol).append("** — ");
            if (saved.isEmpty()) result.append(fr ? "aucune thèse enregistrée." : "no saved thesis.");
            else {
                var t = saved.getFirst();
                links.add("thesis@" + t.id());
                result.append(t.needsReview() ? "needs review" : label(t.status(), false)).append(" · ").append(t.updatedAt().toLocalDate());
                for (String part : List.of(excerpt(t.thesisBody()), excerpt(t.points()))) if (!part.isBlank()) result.append("\n\n").append(part);
                if (!excerpt(t.invalidation()).isBlank()) result.append("\n\n**Invalidation** — ").append(excerpt(t.invalidation()));
                reviews.list(owner, t.id()).stream().limit(3).forEach(r -> result.append("\n- ").append(r.createdAt().toLocalDate()).append(" · ").append(label(r.verdict(), false)));
            }
        } else if (has(q,"hypotheses?|assumptions?|invalidation")) {
            result.append(fr ? " Précise le symbole de la société pour retrouver tes hypothèses." : " Specify the ticker to find your assumptions.");
        }
        return result.append(fr ? "\n\nLe statut indique la fraîcheur de ta révision. Il ne valide pas les hypothèses financières."
                : "\n\nReview status tracks recency. It does not establish financial validity.").toString();
    }

    private static String pct(BigDecimal value) {
        return value.movePointRight(2).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString() + "%";
    }

    private String portfolio(Long owner, boolean fr) {
        var p = portfolios.get(owner);
        var s = p.summary();
        var result = new StringBuilder((fr ? "**Portefeuille** — %d positions valorisées sur %d." : "**Portfolio** — %d of %d holdings priced.")
                .formatted(s.pricedCount(), s.holdingsCount()));
        if (s.mixedCurrencies()) result.append(fr ? " Devises multiples, aucun total converti." : " Mixed currencies, no converted total.");
        else if (s.marketValue() != null && s.currency() != null) {
            result.append(" ").append(s.marketValue()).append(" ").append(s.currency());
            if (s.totalReturnPercent() != null) result.append(fr ? " · rendement " : " · return ").append(pct(s.totalReturnPercent()));
            if (s.asOf() != null) result.append(" · ").append(s.asOf());
        }
        for (var h : p.holdings().stream().limit(16).toList()) {
            result.append("\n- ").append(h.symbol()).append(" × ").append(h.shares());
            if (h.weight() != null) result.append(" · ").append(pct(h.weight()));
            if (h.price() != null && h.currency() != null && h.priceAsOf() != null) result.append(" · ").append(h.price()).append(" ").append(h.currency()).append(" · ").append(h.priceAsOf());
        }
        if (s.holdingsCount() > 16) result.append(fr ? "\nListe partielle." : "\nPartial list.");
        return result.toString();
    }

    private String watchlist(Long owner, boolean fr) {
        var items = watchlists.list(owner);
        return "**Watchlist** (" + items.size() + ") — " + (items.isEmpty() ? (fr ? "aucune société suivie." : "no companies followed.")
                : String.join(", ", items.stream().limit(30).map(i -> i.symbol()).toList()) + (items.size() > 30 ? "…" : ""));
    }

    private String journal(Long owner, boolean fr) {
        var rows = journals.list(owner, PageRequest.of(0, 5, Sort.by("createdAt").descending()));
        return "**Journal** (" + rows.totalItems() + ")" + (rows.items().isEmpty() ? "" : (fr ? " · dernières dates " : " · recent dates ")
                + String.join(", ", rows.items().stream().map(r -> r.createdAt().toLocalDate().toString()).toList()));
    }

    private String usage(Long owner, boolean fr) {
        if (!registry.deepResearchEnabled()) return fr ? "**Deep Research** est désactivé sur cette instance. Aucun lancement n’est possible ici."
                : "**Deep Research** is disabled on this instance.";
        var usage = research.usage(owner);
        return (fr ? "**Deep Research** — %d lancements restants sur %d sur 24 heures glissantes."
                : "**Deep Research** — %d of %d starts remaining over a rolling 24 hours.").formatted(usage.remaining(), usage.limit())
                + (usage.nextSlotAt() == null ? "" : (fr ? " Prochaine place après " : " Next slot after ") + usage.nextSlotAt());
    }

    private String learning(Long owner, String q, Set<String> links, boolean fr) {
        var path = catalog.curriculum();
        if (path.isEmpty()) return fr ? "Je ne vois aucun parcours Learn vérifié ici." : "No verified Learn path is available here.";
        var valid = new LinkedHashMap<String, PlatformRegistry.Card>();
        path.forEach(c -> valid.put(c.resourceId().substring(6), c));
        var rows = progress.list(owner).stream().filter(p -> valid.containsKey(p.lessonId())).toList();
        var finished = rows.stream().filter(r -> r.completed()).map(r -> r.lessonId()).collect(java.util.stream.Collectors.toSet());
        var quizzes = progress.recentQuizzes(owner).stream().filter(a -> valid.containsKey(a.lessonId())).toList();
        var ordered = new LinkedHashSet<PlatformRegistry.Card>();
        var focus = Pattern.compile("\\b(?:sur les |sur la |sur le |sur |about |on )(.+?)(?: en [0-9]+ min.*| dans learn|$)").matcher(q);
        boolean topic = focus.find() && !focus.group(1).startsWith("sapio");
        if (topic) ordered.addAll(catalog.lessonsFor(focus.group(1)));
        var seen = new HashSet<String>();
        var review = new HashSet<String>();
        for (var quiz : quizzes) if (seen.add(quiz.lessonId()) && quiz.score() < quiz.questionCount()) {
            review.add(quiz.lessonId());
            if (!topic) ordered.add(valid.get(quiz.lessonId()));
        }
        boolean completedOnly = has(q, "completed lessons|lecons terminees|cours termines|deja fini");
        if (!topic) {
            rows.stream().filter(p -> !p.completed()).forEach(p -> ordered.add(valid.get(p.lessonId())));
            var level = onboarding.get(owner).experience();
            if (level != null && level.name().equals("COMPLETELY_NEW")) path.stream()
                    .filter(c -> c.detail().toLowerCase(Locale.ROOT).startsWith("beginner")).forEach(ordered::add);
            ordered.addAll(path);
        }
        int budget = minutes(q);
        int used = 0, count = 0;
        var result = new StringBuilder("**Learn** — " + finished.size() + " / " + path.size() + (fr ? " terminées." : " completed."));
        if (!rows.isEmpty()) result.append(fr ? " Dernière activité le " : " Last activity on ").append(rows.getFirst().updatedAt().toLocalDate()).append(".");
        if (!quizzes.isEmpty()) {
            var a = quizzes.getFirst();
            result.append(fr ? " Dernier quiz — " : " Last quiz — ").append(valid.get(a.lessonId()).title()).append(" · ").append(a.score()).append("/").append(a.questionCount());
        }
        for (var lesson : ordered) {
            String id = lesson.resourceId().substring(6);
            if (completedOnly ? !finished.contains(id) : finished.contains(id) && !review.contains(id)) continue;
            var duration = TIME.matcher(lesson.detail());
            if (!duration.find()) continue;
            int cost = Integer.parseInt(duration.group(1));
            if (used + cost > budget && !completedOnly) continue;
            used += cost;
            links.add(lesson.resourceId());
            result.append("\n- ").append(lesson.title()).append(" · ").append(cost).append(" min");
            if (review.contains(id)) result.append(fr ? " · à revoir après le quiz" : " · revisit after the quiz");
            if (++count == 3) break;
        }
        if (count == 0) result.append(fr ? "\nAucune leçon vérifiée ne correspond à ces critères." : "\nNo verified lesson fits those criteria.");
        else if (!completedOnly) result.append(fr ? "\n\nLecture estimée hors quiz — " : "\n\nEstimated reading time excluding quizzes — ").append(used).append(" min.");
        return result.toString();
    }

    static String topic(String q) {
        var matcher = Pattern.compile("\\b(?:sur|concernant|about|for|on) ([a-z0-9][a-z0-9 .-]{0,49})").matcher(q);
        return matcher.find() ? matcher.group(1).strip() : "";
    }

    private String research(Long owner, UUID current, String q, Set<String> links, boolean fr) {
        String term = topic(q).replaceFirst(" (?:et |and )?(?:les |ses )?sources$", "");
        var parts = new ArrayList<String>();
        if (term.isEmpty()) {
            var recent = visits.list(owner).stream().limit(5).map(v -> v.symbol() + " · " + v.lastViewedAt().toLocalDate()).toList();
            if (!recent.isEmpty()) parts.add((fr ? "Sociétés consultées — " : "Recent company visits — ") + String.join(", ", recent));
        }
        for (var run : research.history(owner, term)) {
            String line = "**Deep Research** · " + run.status() + " · " + excerpt(run.question());
            if (run.answerId() != null) {
                var answer = messages.findByIdAndConversationIdAndConversationUserId(run.answerId(), run.conversationId(), owner)
                        .map(m -> MessageResponse.from(m, json));
                if (answer.isPresent()) {
                    var m = answer.get();
                    line += "\n" + m.createdAt() + "\n" + excerpt(m.content()) + "\n" + sources(m, fr);
                }
            }
            parts.add(line);
            links.add("conversation:" + run.conversationId() + (run.answerId() == null ? "" : "@" + run.answerId()));
            if (parts.size() >= 3 || has(q, "derniere?|latest|last")) break;
        }
        if (links.stream().noneMatch(id -> id.startsWith("conversation:"))) parts.add(history(owner, current, q, links, fr));
        return String.join("\n\n", parts);
    }

    /** Reopen only a server-selected card. No query or identifier supplied by the model. */
    public String reopen(Long owner, String key, boolean fr) {
        users.require(owner);
        if (key.startsWith("conversation:") && registry.available("sapio")) {
            var ids = key.substring(13).split("@", 2);
            UUID id = UUID.fromString(ids[0]);
            if (ids.length == 2) {
                return messages.findByIdAndConversationIdAndConversationUserId(UUID.fromString(ids[1]), id, owner)
                        .filter(m -> m.getRole().name().equals("ASSISTANT"))
                        .map(m -> MessageResponse.from(m, json))
                        .map(m -> excerpt(m.content()) + "\n" + sources(m, fr)).orElse("");
            }
            return messages.findAllByConversationIdAndConversationUserId(id, owner,
                    PageRequest.of(0, 12, Sort.by("sequenceNumber").descending())).stream()
                    .filter(m -> m.getRole().name().equals("ASSISTANT"))
                    .map(m -> MessageResponse.from(m, json))
                    .map(m -> excerpt(m.content()) + "\n" + sources(m, fr)).filter(s -> !s.startsWith("\n"))
                    .findFirst().orElse("");
        }
        if (key.startsWith("learn:") && registry.available("learn")) {
            var card = registry.resolve(key);
            if (card == null) return "";
            var path = catalog.curriculum().stream().filter(c -> c.resourceId().equals(key)
                    || c.route().startsWith(card.route() + "/")).toList();
            if (path.isEmpty()) return "";
            var done = progress.list(owner).stream().filter(p -> p.completed())
                    .map(p -> "learn:" + p.lessonId()).collect(java.util.stream.Collectors.toSet());
            var finished = path.stream().filter(c -> done.contains(c.resourceId())).toList();
            var text = new StringBuilder(card.title() + " · " + finished.size() + "/" + path.size());
            for (var c : finished.stream().limit(8).toList()) text.append("\n✓ ").append(c.title());
            path.stream().filter(c -> !done.contains(c.resourceId())).findFirst()
                    .ifPresent(c -> text.append(fr ? "\nÀ poursuivre — " : "\nContinue — ").append(c.title()));
            if ("lesson".equals(catalog.kind(key))) {
                var attempts = progress.attempts(owner, key.substring(6)).stream().limit(3).toList();
                for (var attempt : attempts) text.append("\nQuiz · ").append(attempt.submittedAt().toLocalDate())
                        .append(" · ").append(attempt.score()).append("/").append(attempt.questionCount());
                if (attempts.isEmpty()) text.append(fr ? "\nAucun quiz enregistré." : "\nNo quiz attempts recorded.");
                else if (attempts.getFirst().score() < attempts.getFirst().questionCount()) {
                    var item = registry.material(key);
                    if (item != null && !item.quizObjectives().isEmpty())
                        text.append(fr ? "\nObjectifs du quiz (erreurs individuelles indisponibles) — "
                                : "\nQuiz objectives (individual errors unavailable) — ").append(String.join(" · ", item.quizObjectives()));
                }
            }
            return text.toString();
        }
        if (key.startsWith("thesis@") && registry.available("thesis")) {
            try {
                var t = theses.get(owner, Long.parseLong(key.substring(7)));
                return "**" + t.symbol() + "** · " + (t.needsReview() ? "Needs review" : label(t.status(), fr))
                        + "\n" + excerpt(t.thesisBody()) + "\n" + excerpt(t.points()) + "\n" + excerpt(t.invalidation());
            } catch (com.quantora.backend.common.exception.NotFoundException unavailable) { return ""; }
        }
        if (!registry.available(key)) return "";
        return switch (key) {
            case "plan" -> plan(owner, fr);
            case "portfolio" -> portfolio(owner, fr);
            case "watchlist" -> watchlist(owner, fr);
            case "journal" -> journal(owner, fr);
            case "thesis", "thesis-health" -> thesis(owner, List.of(), "", fr, new LinkedHashSet<>());
            default -> "";
        };
    }

    private String sources(MessageResponse m, boolean fr) {
        var names = new LinkedHashSet<String>();
        if (m.citations() != null) for (var citation : m.citations()) {
            String source = excerpt(citation.path("sourceName").asString("") + " " + citation.path("title").asString(""));
            if (!source.isBlank()) names.add(source);
            if (names.size() >= 5) break;
        }
        return names.isEmpty() ? (fr ? "Aucune source enregistrée sur cette réponse." : "No sources recorded for this answer.")
                : "**Sources** — " + String.join(" · ", names);
    }

    private String history(Long owner, UUID conversation, String q, Set<String> links, boolean fr) {
        if (q.contains("source")) {
            return conversations.listMessages(owner, conversation, PageRequest.of(0, 6, Sort.by("sequenceNumber").descending())).items().stream()
                    .filter(m -> m.role().name().equals("ASSISTANT")).findFirst().map(m -> sources(m, fr)).orElse("");
        }
        var chats = conversations.list(owner, topic(q), PageRequest.of(0, 5, Sort.by("updatedAt").descending())).items().stream()
                .filter(c -> !c.id().equals(conversation)).limit(3).map(c -> {
                    links.add("conversation:" + c.id());
                    return excerpt(c.title()) + " · " + c.updatedAt();
                }).toList();
        return chats.isEmpty() ? (fr ? "Aucune conversation correspondante." : "No matching conversation.")
                : (fr ? "Conversations retrouvées par titre — " : "Chats matching by title — ") + String.join("\n", chats);
    }
}
