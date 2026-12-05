package io.github.wickidcow.slimeworks.guide;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Immutable, startup-only guide metadata. No item registration or gameplay implied. */
public record GuideCatalog(List<Category> categories, List<Addon> addons) {
    private static final Pattern KEY = Pattern.compile("[a-z0-9_]+");
    private static final Pattern SHA = Pattern.compile("[0-9a-f]{40}");
    public record Category(String id, String title, String icon) {}
    public record Addon(String id, String title, String repository, String sourceCommit) {}

    public GuideCatalog {
        categories = List.copyOf(categories);
        addons = List.copyOf(addons);
        validateIds(categories.stream().map(Category::id).toList());
        validateIds(addons.stream().map(Addon::id).toList());
        for (Category category : categories) {
            if (category.title().isBlank() || category.icon().isBlank()) {
                throw new IllegalArgumentException("Missing category title/icon: " + category.id());
            }
        }
        for (Addon addon : addons) {
            if (addon.title().isBlank() || !addon.repository().matches("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")
                    || !SHA.matcher(addon.sourceCommit()).matches()) {
                throw new IllegalArgumentException("Invalid addon provenance: " + addon.id());
            }
        }
    }

    public static GuideCatalog load() throws IOException {
        return new GuideCatalog(read("catalog/core.tsv", 3, f -> new Category(f[0], f[1], f[2])),
                read("catalog/addons.tsv", 4, f -> new Addon(f[0], f[1], f[2], f[3])));
    }

    private static void validateIds(List<String> ids) {
        var seen = new HashSet<String>();
        for (String id : ids) {
            if (!KEY.matcher(id).matches() || !seen.add(id)) {
                throw new IllegalArgumentException("Invalid or duplicate guide ID: " + id);
            }
        }
    }

    private static <T> List<T> read(String path, int columns, Function<String[], T> mapper) throws IOException {
        InputStream resource = Objects.requireNonNull(GuideCatalog.class.getClassLoader().getResourceAsStream(path), path);
        try (var reader = new BufferedReader(new InputStreamReader(resource, StandardCharsets.UTF_8))) {
            return reader.lines().filter(line -> !line.isBlank()).map(line -> {
                String[] fields = line.split("\\t", -1);
                if (fields.length != columns) throw new IllegalArgumentException("Malformed row in " + path);
                return mapper.apply(fields);
            }).toList();
        }
    }
}
