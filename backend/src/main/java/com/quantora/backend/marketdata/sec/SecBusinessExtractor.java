package com.quantora.backend.marketdata.sec;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.TextNode;
import org.jsoup.parser.Parser;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/** Adapts the ingestion parser's visible-block, TOC and bounded-table rules to the Spring read path. */
final class SecBusinessExtractor {
    private static final Pattern SPACE = Pattern.compile("[\\s\\p{Z}]+");
    private static final Pattern HIDDEN = Pattern.compile("display\\s*:\\s*none|visibility\\s*:\\s*hidden", Pattern.CASE_INSENSITIVE);
    private static final Pattern ITEM = Pattern.compile("^item(1[ab-c]?|[23456]|7a?|8|9[a-c]?|1[0-6])[.:-](.+)$");
    private static final Pattern SEGMENT = Pattern.compile("^(?:note)?\\d+[.\\-–—:]*(?:reportable|operating|business)?segments?(?:information|reporting|andgeographic(?:information|data)?|andcorporate|&corporate|informationandgeographicdata)?[.]?$");
    private static final Pattern NOTE = Pattern.compile("^(?:note\\s*\\d+\\s*[.\\-–—:]?\\s*\\p{L}|\\d{1,2}\\s*[.\\-–—:]\\s+\\p{L}).+",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern PAGE = Pattern.compile("^(?:\\d+|item\\s+\\d+[a-z]?(?:\\s*,\\s*\\d+[a-z]?)*|table of contents|.{1,60}form 10-k\\s*\\|\\s*\\d+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern BOLD = Pattern.compile("font-weight\\s*:\\s*(?:bold|[6-9]00)|text-decoration\\s*:\\s*underline", Pattern.CASE_INSENSITIVE);
    private static final Set<String> TEXT_TAGS = Set.of("div", "p", "li", "blockquote", "pre", "figcaption", "center");
    private static final int MAX_BLOCKS = 6000;

    private SecBusinessExtractor() {}

    record Cell(String text, int rowspan, int colspan, boolean header) {}
    record Block(String type, String text, String anchor, List<List<Cell>> rows) {}
    record Section(String id, List<Block> blocks) {}

    static List<Block> blocks(byte[] html) throws IOException {
        var doc = Jsoup.parse(new ByteArrayInputStream(html), null, "", Parser.htmlParser().setTrackErrors(0));
        doc.select("script, style, nav, noscript, iframe, template, ix|hidden, ix|header, [hidden], [aria-hidden=true], [role=navigation]").remove();
        doc.select("[style]").stream().filter(e -> HIDDEN.matcher(e.attr("style")).find()).toList().forEach(Element::remove);
        var blocks = new ArrayList<Block>();
        collect(doc.body(), blocks, null, 0);
        return blocks;
    }

    static List<Section> extract(byte[] html) throws IOException {
        var blocks = blocks(html);
        var sections = new ArrayList<Section>();
        addItem(sections, blocks, "business", "1", "business", Set.of("1a", "1b", "1c", "2"));
        addItem(sections, blocks, "risks", "1a", "riskfactors", Set.of("1b", "1c", "2"));
        addItem(sections, blocks, "management", "7", "management", Set.of("7a", "8"));
        if (sections.stream().noneMatch(s -> s.id().equals("management"))) addReferencedManagement(sections, blocks);
        int statements = findItem(blocks, 0, "8", "financialstatements");
        if (statements >= 0) {
            int end = nextItem(blocks, statements + 1, Set.of("9", "9a"));
            if (end > statements && !addSegments(sections, blocks, statements + 1, end)) {
                // Some filers incorporate the financial statements by reference to Part IV in the same document.
                int partFour = nextItem(blocks, end, Set.of("15"));
                if (partFour >= 0) addSegments(sections, blocks, partFour + 1, blocks.size());
            }
        }
        return List.copyOf(sections);
    }

    private static boolean addSegments(List<Section> sections, List<Block> blocks, int from, int end) {
        for (int i = from; i < end; i++) {
            Block block = blocks.get(i);
            if (block.text() == null || !SEGMENT.matcher(compact(block.text())).matches()) continue;
            int stop = i + 1;
            while (stop < end && !startsNote(blocks.get(stop), compact(block.text()).startsWith("note")) && !isEndMatter(blocks.get(stop))) stop++;
            if (stop < blocks.size() && addSlice(sections, blocks, "segments", i + 1, stop, 1)) return true;
        }
        return false;
    }

    private static boolean isEndMatter(Block block) {
        return block.text() != null && compact(block.text()).matches("signatures|reportofindependentregisteredpublicaccountingfirm|part(?:iii|iv)|item\\d+.*|pursuanttotherequirementsofthesecuritiesexchangeact.*");
    }

    private static void addReferencedManagement(List<Section> sections, List<Block> blocks) {
        int item = findItem(blocks, 0, "7", "management");
        if (item < 0 || item + 1 >= blocks.size()) return;
        String pointer = blocks.get(item + 1).text();
        if (pointer == null || !compact(pointer).matches(".*management.*discussion.*(?:appearsonpage|incorporatedbyreference).*")) return;
        for (int i = item + 2; i + 1 < blocks.size(); i++) {
            String title = blocks.get(i).text();
            String intro = blocks.get(i + 1).text();
            if (title == null || intro == null || !compact(title).matches("management[’']sdiscussionandanalysis")
                    || !compact(intro).matches("thefollowingismanagement.*")) continue;
            for (int end = i + 2; end < blocks.size(); end++) {
                String text = blocks.get(end).text();
                if (text != null && compact(text).matches("management[’']sreportoninternalcontroloverfinancialreporting|reportofindependentregisteredpublicaccountingfirm")) {
                    addSlice(sections, blocks, "management", i + 1, end, 2);
                    return;
                }
            }
        }
    }

    private static boolean startsNote(Block block, boolean explicit) {
        return block.type().equals("heading") && block.text() != null && block.text().length() < 130
                && (!explicit || compact(block.text()).startsWith("note")) && NOTE.matcher(block.text()).matches();
    }

    private static void addItem(List<Section> sections, List<Block> blocks, String id,
                                String item, String title, Set<String> following) {
        for (int from = 0; from < blocks.size();) {
            int start = findItem(blocks, from, item, title);
            if (start < 0) return;
            int end = nextItem(blocks, start + 1, following);
            if (end > start && addSlice(sections, blocks, id, start + 1, end, 2)) return;
            from = start + 1;
        }
    }

    private static boolean addSlice(List<Section> sections, List<Block> blocks, String id, int start, int end, int min) {
        var slice = blocks.subList(start, end).stream().filter(b -> b.text() == null || !compact(b.text()).matches("part(?:i{1,3}|iv)(?:and(?:i{1,3}|iv))?|management[’']sdiscussionandanalysis|notestoconsolidatedfinancialstatements")).toList();
        long substantive = slice.stream().filter(b -> b.rows() != null || (b.text() != null && b.text().length() >= 95)).count();
        if (substantive < min || slice.stream().anyMatch(b -> item(b) != null)) return false;
        sections.add(new Section(id, List.copyOf(slice)));
        return true;
    }

    private static int findItem(List<Block> blocks, int from, String number, String title) {
        for (int i = from; i < blocks.size(); i++) {
            var match = item(blocks.get(i));
            if (match != null && match.group(1).equals(number) && match.group(2).startsWith(title)) return i;
        }
        return -1;
    }

    private static int nextItem(List<Block> blocks, int from, Set<String> numbers) {
        for (int i = from; i < blocks.size(); i++) {
            var match = item(blocks.get(i));
            if (match != null && numbers.contains(match.group(1))) return i;
        }
        return -1;
    }

    private static java.util.regex.Matcher item(Block block) {
        if (block.text() == null || block.text().length() > 165) return null;
        var match = ITEM.matcher(compact(block.text()));
        return match.matches() ? match : null;
    }

    private static void collect(Element e, List<Block> blocks, String inheritedAnchor, int depth) throws IOException {
        if (depth > 180 || blocks.size() >= MAX_BLOCKS) throw new IOException("SEC filing exceeds extraction limits.");
        String tag = e.normalName();
        String id = e.id().isEmpty() ? e.attr("name") : e.id();
        String anchor = id.matches("[a-zA-Z0-9_.:-]{1,180}") ? id : inheritedAnchor;
        if (tag.equals("a") && e.attr("href").startsWith("#")) return;
        if (tag.equals("table")) {
            if (e.select("a[href^=#]").size() >= 3 && compact(e.text()).contains("item1")) return;
            var cells = e.select("td, th");
            if (cells.size() != 1 || !e.select("table").stream().allMatch(t -> t == e)) {
                var rows = table(e);
                if (!rows.isEmpty()) blocks.add(new Block("table", null, anchor, rows));
                return;
            }
        }
        boolean heading = tag.matches("h[1-6]");
        if ((heading || TEXT_TAGS.contains(tag) || tag.equals("td")) &&
                e.children().stream().noneMatch(child -> (child.isBlock() && !child.normalName().equals("br")) || child.selectFirst("p, div, table, ul, ol, h1, h2, h3, h4, h5, h6") != null)) {
            if (e.selectFirst("a[href^=#]") != null && clean(e.text()).length() < 175
                    && (clean(e.text()).equals(clean(e.selectFirst("a[href^=#]").text()))
                    || compact(e.text()).matches("item\\d.*"))) return;
            String value = clean(e.wholeText());
            if (!value.isEmpty() && !PAGE.matcher(value).matches()) {
                boolean styled = value.length() < 150 && (BOLD.matcher(e.attr("style")).find()
                        || (!e.children().isEmpty() && e.children().stream().allMatch(child ->
                        child.normalName().matches("b|strong") || BOLD.matcher(child.attr("style")).find())));
                String marker = value.replaceFirst("^[•●▪]\\s*", "");
                String type = "text";
                if (tag.equals("li") && e.parent().normalName().equals("ol")) type = "ordered-list";
                else if (tag.equals("li") || !marker.equals(value)) type = "list";
                else if (heading || styled) type = "heading";
                blocks.add(new Block(type, value, anchor, null));
            }
            return;
        }
        for (var node : e.childNodes()) {
            if (node instanceof Element child) collect(child, blocks, anchor, depth + 1);
            else if (node instanceof TextNode text && !text.isBlank()) {
                blocks.add(new Block("text", clean(text.getWholeText()), anchor, null));
            }
        }
    }

    private static List<List<Cell>> table(Element e) {
        if (e.select("table").stream().anyMatch(t -> t != e)) return List.of();
        var rows = e.select("tr");
        if (rows.size() > 500) return List.of();
        var occupied = new boolean[rows.size()][128];
        var result = new ArrayList<List<Cell>>();
        int cellCount = 0;
        for (int r = 0; r < rows.size(); r++) {
            var row = rows.get(r);
            var cells = new ArrayList<Cell>();
            int c = 0;
            for (var cell : row.children()) {
                if (!cell.normalName().matches("td|th")) continue;
                int down = span(cell, "rowspan");
                int across = span(cell, "colspan");
                while (c < 128 && occupied[r][c]) c++;
                if (++cellCount > 3000 || down < 1 || across < 1 || down > rows.size() - r || across > 128 - c) return List.of();
                for (int y = r; y < r + down; y++) {
                    for (int x = c; x < c + across; x++) {
                        if (occupied[y][x]) return List.of();
                        occupied[y][x] = true;
                    }
                }
                c += across;
                cells.add(new Cell(clean(cell.wholeText()), down, across,
                        cell.normalName().equals("th") || row.parent().normalName().equals("thead")));
            }
            result.add(List.copyOf(cells));
        }
        return result.stream().flatMap(List::stream).anyMatch(cell -> !cell.text().isBlank()) ? List.copyOf(result) : List.of();
    }

    private static int span(Element cell, String attr) {
        String value = cell.attr(attr);
        return value.isEmpty() ? 1 : value.matches("[0-9]{1,3}") ? Integer.parseInt(value) : 0;
    }

    private static String clean(String value) {
        return SPACE.matcher(value).replaceAll(" ").strip();
    }

    private static String compact(String value) {
        return SPACE.matcher(value).replaceAll("").toLowerCase(Locale.ROOT);
    }
}
