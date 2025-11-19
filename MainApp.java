// MainApp.java
// JavaFX GUI refactor of your MenuDriver console program.
// - Uses the SAME CSV format your console app expects: course,title,author,price,required
// - Keeps Books immutable and unchanged
// - Provides buttons for your prior reports (all books, course report, top-N, price stats)
// - Styles with BootstrapFX (org.kordamp.bootstrapfx.BootstrapFX)

import javafx.application.Application;
import javafx.beans.binding.Bindings;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.*;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.kordamp.bootstrapfx.BootstrapFX;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

public class MainApp extends Application {

    // ---- UI state/model -----------------------------------------------------
    private final ObservableList<Books> master = FXCollections.observableArrayList();
    private FilteredList<Books> filtered;

    private TableView<Books> table;
    private TextField searchField;
    private Label status;

    // Remember where the CSV was loaded from so we can create sibling "reports/"
    private Path currentCsvPath;

    // Default path (mirrors your console DEFAULT_DATA_PATH for convenience)
    private static final String DEFAULT_DATA_PATH = "src/data/inventory_textbooks.csv";

    // -------------------------------------------------------------------------
    @Override
    public void start(Stage stage) {
        stage.setTitle("NRCC Bookstore — JavaFX + BootstrapFX");

        // Header
        Label header = new Label("NRCC Bookstore — Inventory & Adoptions");
        header.getStyleClass().addAll("h3"); // BootstrapFX sizing

        // Search
        searchField = new TextField();
        searchField.setPromptText("Search title / author / course…");
        searchField.textProperty().addListener((obs, old, val) -> applyFilter());

        Button btnClear = new Button("Clear");
        btnClear.getStyleClass().addAll("btn", "btn-outline-secondary");
        btnClear.setOnAction(e -> {
            searchField.clear();
            applyFilter();
        });

        HBox searchRow = new HBox(8, new Label("Search:"), searchField, btnClear);
        searchRow.setAlignment(Pos.CENTER_LEFT);

        // Table
        table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);

        TableColumn<Books, String> titleCol = new TableColumn<>("Title");
        titleCol.setCellValueFactory(new PropertyValueFactory<>("title"));

        TableColumn<Books, String> authorCol = new TableColumn<>("Author");
        authorCol.setCellValueFactory(new PropertyValueFactory<>("author"));

        TableColumn<Books, String> priceCol = new TableColumn<>("Price");
        // Render double as currency-like text while keeping column sortable
        priceCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(String.format("$%.2f", c.getValue().getPrice())));

        TableColumn<Books, String> courseCol = new TableColumn<>("Course");
        courseCol.setCellValueFactory(new PropertyValueFactory<>("courseCode"));

        TableColumn<Books, String> tagCol = new TableColumn<>("Tag");
        tagCol.setCellValueFactory(c -> {
            Books b = c.getValue();
            String course = b.getCourseCode();
            String tag = b.isRequired() ? "[Required]" : (course == null || course.isBlank() ? "—" : "[Optional]");
            return new ReadOnlyStringWrapper(tag);
        });

        table.getColumns().addAll(titleCol, authorCol, priceCol, courseCol, tagCol);

        filtered = new FilteredList<>(master, b -> true);
        table.setItems(filtered);

        // Buttons (mirror your menu options where it makes sense)
        Button btnLoad = new Button("Load CSV");
        btnLoad.getStyleClass().addAll("btn", "btn-primary");
        btnLoad.setOnAction(e -> doLoadCsv(stage));

        Button btnAllReport = new Button("Save ALL BOOKS report");
        btnAllReport.getStyleClass().addAll("btn", "btn-outline-primary");
        btnAllReport.disableProperty().bind(Bindings.isEmpty(master));
        btnAllReport.setOnAction(e -> saveAllBooksReport());

        Button btnCourseReport = new Button("Save COURSE report");
        btnCourseReport.getStyleClass().addAll("btn", "btn-outline-primary");
        btnCourseReport.disableProperty().bind(Bindings.isEmpty(master));
        btnCourseReport.setOnAction(e -> saveCourseReportDialog());

        Button btnTopN = new Button("Export TOP-N");
        btnTopN.getStyleClass().addAll("btn", "btn-outline-primary");
        btnTopN.disableProperty().bind(Bindings.isEmpty(master));
        btnTopN.setOnAction(e -> exportTopNDialog());

        Button btnStats = new Button("Export PRICE STATS");
        btnStats.getStyleClass().addAll("btn", "btn-outline-primary");
        btnStats.disableProperty().bind(Bindings.isEmpty(master));
        btnStats.setOnAction(e -> exportPriceStats());

        Button btnFilterCourse = new Button("Filter by Course");
        btnFilterCourse.getStyleClass().addAll("btn", "btn-outline-secondary");
        btnFilterCourse.disableProperty().bind(Bindings.isEmpty(master));
        btnFilterCourse.setOnAction(e -> filterByCourseDialog());

        Button btnClearFilter = new Button("Clear Course Filter");
        btnClearFilter.getStyleClass().addAll("btn", "btn-outline-secondary");
        btnClearFilter.setOnAction(e -> applyFilter()); // resets to search-only

        HBox buttonRow = new HBox(8, btnLoad, btnAllReport, btnCourseReport, btnTopN, btnStats, btnFilterCourse, btnClearFilter);
        buttonRow.setAlignment(Pos.CENTER_LEFT);
        buttonRow.setPadding(new Insets(4, 0, 0, 0));

        // Status footer
        status = new Label("Load a CSV to begin.");
        status.getStyleClass().addAll("text-muted");

        // Layout
        VBox top = new VBox(8, header, searchRow, buttonRow);
        top.setPadding(new Insets(12));

        BorderPane root = new BorderPane();
        root.setTop(top);
        root.setCenter(table);
        root.setBottom(new VBox(new Separator(), padded(status, 8, 12)));

        VBox.setVgrow(table, Priority.ALWAYS);
        BorderPane.setMargin(table, new Insets(8, 12, 12, 12));

        Scene scene = new Scene(root, 980, 620);
        // Attach BootstrapFX stylesheet
        scene.getStylesheets().add(BootstrapFX.bootstrapFXStylesheet());
        stage.setScene(scene);
        stage.show();

        // Try to auto-load default path (optional; harmless if missing)
        Path defaultPath = Paths.get(DEFAULT_DATA_PATH);
        if (Files.exists(defaultPath)) {
            loadCsv(defaultPath);
        }
    }

    private Pane padded(Control c, double v, double h) {
        HBox box = new HBox(c);
        box.setPadding(new Insets(v, h, v, h));
        return box;
    }

    // -------------------------------------------------------------------------
    // CSV LOAD
    private void doLoadCsv(Stage stage) {
        FileChooser fc = new FileChooser();
        fc.setTitle("Open Inventory CSV");
        fc.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV Files", "*.csv"));
        if (currentCsvPath != null && Files.exists(currentCsvPath)) {
            fc.setInitialDirectory(currentCsvPath.getParent().toFile());
        }
        File f = fc.showOpenDialog(stage);
        if (f != null) {
            loadCsv(f.toPath());
        }
    }

    private void loadCsv(Path path) {
        try {
            List<Books> rows = readBooksCsv(path);
            master.setAll(rows);
            currentCsvPath = path;
            status.setText(String.format("Loaded %d rows from %s", rows.size(), path.toString()));
        } catch (IOException ex) {
            showError("Load Error", "Could not read CSV:\n" + ex.getMessage());
        }
    }

    // Reads CSV matching your console format: course,title,author,price,required
    // Header is optional. 'required' = "Required" (true) or anything else/blank (false).
    private List<Books> readBooksCsv(Path path) throws IOException {
        List<Books> rows = new ArrayList<>();
        try (BufferedReader br = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            String line;
            boolean first = true;
            while ((line = br.readLine()) != null) {
                if (line.isBlank()) continue;

                // Header detection (same approach as your console)
                if (first && looksLikeHeader(line)) {
                    first = false;
                    continue;
                }
                first = false;

                String[] p = line.split(",", -1);
                if (p.length != 5) continue;

                String course = p[0].trim();
                String title = p[1].trim();
                String author = p[2].trim();
                String priceStr = p[3].trim();
                String requiredStr = p[4].trim();

                if (title.isEmpty() || author.isEmpty()) continue;

                double price;
                try {
                    price = Double.parseDouble(priceStr);
                    if (price < 0) continue;
                } catch (NumberFormatException nfe) {
                    continue;
                }

                boolean required = requiredStr.equalsIgnoreCase("Required");
                rows.add(new Books(title, author, price, course, required));
            }
        }
        return rows;
    }

    private boolean looksLikeHeader(String line) {
        String lower = line.toLowerCase(Locale.ROOT);
        return lower.contains("course") && lower.contains("title") && lower.contains("author");
    }

    // -------------------------------------------------------------------------
    // SEARCH & FILTER
    private void applyFilter() {
        final String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        filtered.setPredicate(b -> {
            if (q.isEmpty()) return true;
            return (b.getTitle() != null && b.getTitle().toLowerCase(Locale.ROOT).contains(q))
                    || (b.getAuthor() != null && b.getAuthor().toLowerCase(Locale.ROOT).contains(q))
                    || (b.getCourseCode() != null && b.getCourseCode().toLowerCase(Locale.ROOT).contains(q));
        });
        status.setText(String.format("Showing %d of %d", filtered.size(), master.size()));
    }

    private void filterByCourseDialog() {
        TextInputDialog dlg = new TextInputDialog();
        dlg.setTitle("Filter by Course");
        dlg.setHeaderText("Enter a course code (e.g., CSC 222)");
        dlg.setContentText("Course:");
        dlg.getDialogPane().getStylesheets().add(BootstrapFX.bootstrapFXStylesheet());
        dlg.getDialogPane().getStyleClass().add("alert"); // bootstrap-ish styling

        Optional<String> ans = dlg.showAndWait();
        ans.ifPresent(code -> {
            String norm = code.trim().toLowerCase(Locale.ROOT);
            filtered.setPredicate(b ->
                    b.getCourseCode() != null && b.getCourseCode().toLowerCase(Locale.ROOT).equals(norm)
                            && matchesSearch(b)); // honor current search text too
            status.setText(String.format("Filter: course=%s • Showing %d of %d", code, filtered.size(), master.size()));
        });
    }

    private boolean matchesSearch(Books b) {
        final String q = searchField.getText() == null ? "" : searchField.getText().trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) return true;
        return (b.getTitle() != null && b.getTitle().toLowerCase(Locale.ROOT).contains(q))
                || (b.getAuthor() != null && b.getAuthor().toLowerCase(Locale.ROOT).contains(q))
                || (b.getCourseCode() != null && b.getCourseCode().toLowerCase(Locale.ROOT).contains(q));
    }

    // -------------------------------------------------------------------------
    // REPORTS (mirror MenuDriver options)
    private void saveAllBooksReport() {
        if (master.isEmpty()) { showInfo("Nothing to export", "No data loaded."); return; }

        Path outPath = resolveReportsPath("all_books_report.txt");
        if (outPath == null) return;

        String ts = nowTs();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(outPath, StandardCharsets.UTF_8))) {
            out.printf("All Books Report  (%s)%n", ts);
            out.println("---------------------------------------------------------------------------");
            out.printf("%-30.30s %-22.22s %10s %-10.10s %-10.10s%n",
                    "Title","Author","Price","Course","Tag");
            out.println("---------------------------------------------------------------------------");
            double total = 0.0;
            for (Books b : master) {
                String course = b.getCourseCode().isBlank() ? "—" : b.getCourseCode();
                String tag = b.isRequired() ? "[Required]" : (course.equals("—") ? "—" : "[Optional]");
                out.printf("%-30.30s %-22.22s $%9.2f %-10.10s %-10.10s%n",
                        b.getTitle(), b.getAuthor(), b.getPrice(), course, tag);
                total += b.getPrice();
            }
            out.println("---------------------------------------------------------------------------");
            out.printf("Total books: %d%n", master.size());
            out.printf("Grand total value: $%.2f%n", total);
        } catch (IOException e) {
            showError("Write Error", e.getMessage());
            return;
        }
        showInfo("Saved", "Saved report:\n" + outPath.toString());
    }

    private void saveCourseReportDialog() {
        if (master.isEmpty()) { showInfo("Nothing to export", "No data loaded."); return; }

        TextInputDialog dlg = new TextInputDialog();
        dlg.setTitle("Course Report");
        dlg.setHeaderText("Enter a course code (e.g., CSC 222)");
        dlg.setContentText("Course:");
        dlg.getDialogPane().getStylesheets().add(BootstrapFX.bootstrapFXStylesheet());
        dlg.getDialogPane().getStyleClass().add("alert");

        Optional<String> ans = dlg.showAndWait();
        ans.ifPresent(this::saveCourseReport);
    }

    private void saveCourseReport(String codeInput) {
        String code = codeInput.trim();
        if (code.isEmpty()) { showInfo("Course required", "Course code cannot be blank."); return; }

        String norm = code.toLowerCase(Locale.ROOT);
        List<Books> matches = new ArrayList<>();
        List<Books> seen = new ArrayList<>();

        int totalForCourse = 0;
        for (Books b : master) {
            if (!b.getCourseCode().isBlank() && b.getCourseCode().toLowerCase(Locale.ROOT).equals(norm)) {
                totalForCourse++;
                if (!seenByTitleAuthor(seen, b)) {
                    seen.add(b);
                    matches.add(b);
                }
            }
        }

        if (matches.isEmpty()) {
            showInfo("No results", "No textbook adoptions found for " + code + ".");
            return;
        }

        double req = 0.0, opt = 0.0;
        for (Books b : matches) {
            if (b.isRequired()) req += b.getPrice();
            else opt += b.getPrice();
        }
        double grand = req + opt;

        String fileSafe = code.replaceAll("\\s+", "");
        Path outPath = resolveReportsPath("course_" + fileSafe + "_report.txt");
        if (outPath == null) return;

        String ts = nowTs();
        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(outPath, StandardCharsets.UTF_8))) {
            out.printf("Course Textbook Report — %s (%s)%n", code, ts);
            out.println("---------------------------------------------------------------------------");
            out.printf("%-30.30s %-22.22s %10s %-10.10s%n", "Title","Author","Price","Tag");
            out.println("---------------------------------------------------------------------------");
            for (Books b : matches) {
                String tag = b.isRequired() ? "[Required]" : "[Optional]";
                out.printf("%-30.30s %-22.22s $%9.2f %-10.10s%n",
                        b.getTitle(), b.getAuthor(), b.getPrice(), tag);
            }
            out.println("---------------------------------------------------------------------------");
            out.printf("Required subtotal: $%.2f%n", req);
            out.printf("Optional subtotal: $%.2f%n", opt);
            out.printf("Grand total:     $%.2f%n", grand);
            out.printf("(%d unique books; %d duplicates ignored)%n", matches.size(), totalForCourse - matches.size());
        } catch (IOException e) {
            showError("Write Error", e.getMessage());
            return;
        }

        showInfo("Saved", String.format("Saved course report for %s:\n%s\n(%d unique; %d duplicate(s) ignored)",
                code, outPath.toString(), matches.size(), totalForCourse - matches.size()));
    }

    private void exportTopNDialog() {
        if (master.isEmpty()) { showInfo("Nothing to export", "No data loaded."); return; }

        TextInputDialog dlg = new TextInputDialog("5");
        dlg.setTitle("Export TOP-N");
        dlg.setHeaderText("Enter N for Top-N (1.." + master.size() + ")");
        dlg.setContentText("N:");
        dlg.getDialogPane().getStylesheets().add(BootstrapFX.bootstrapFXStylesheet());
        dlg.getDialogPane().getStyleClass().add("alert");

        Optional<String> ans = dlg.showAndWait();
        if (ans.isEmpty()) return;

        int n;
        try {
            n = Integer.parseInt(ans.get().trim());
            if (n < 1 || n > master.size()) {
                showInfo("Invalid N", "Please enter a value between 1 and " + master.size() + ".");
                return;
            }
        } catch (NumberFormatException nfe) {
            showInfo("Invalid N", "Please enter a whole number.");
            return;
        }

        exportTopN(n);
    }

    private void exportTopN(int n) {
        List<Books> copy = new ArrayList<>(master);
        copy.sort((a, b) -> Double.compare(b.getPrice(), a.getPrice()));
        List<Books> top = new ArrayList<>(copy.subList(0, n));

        double total = 0.0;
        for (Books b : top) total += b.getPrice();
        double avg = total / n;

        Path outPath = resolveReportsPath("top" + n + ".txt");
        if (outPath == null) return;

        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(outPath, StandardCharsets.UTF_8))) {
            out.println("Top " + n + " Most Expensive Books");
            out.println("---------------------------------------------------------------------------");
            out.printf("%-4s %-30.30s %-22.22s %10s%n", "#", "Title", "Author", "Price");
            out.println("---------------------------------------------------------------------------");
            int rank = 1;
            for (Books b : top) {
                out.printf("%-4d %-30.30s %-22.22s $%9.2f%n",
                        rank++, b.getTitle(), b.getAuthor(), b.getPrice());
            }
            out.println("---------------------------------------------------------------------------");
            out.printf("Top-" + n + " total value: $%.2f%n", total);
            out.printf("Average of top " + n + ": $%.2f%n", avg);
        } catch (IOException e) {
            showError("Write Error", e.getMessage());
            return;
        }
        showInfo("Saved", "Saved:\n" + outPath.toString());
    }

    private void exportPriceStats() {
        if (master.isEmpty()) { showInfo("Nothing to export", "No data loaded."); return; }

        List<Double> prices = new ArrayList<>();
        for (Books b : master) prices.add(b.getPrice());
        Collections.sort(prices);

        int n = prices.size();
        double min = prices.get(0);
        double max = prices.get(n - 1);
        double sum = 0.0;
        for (double p : prices) sum += p;
        double avg = sum / n;
        double median = (n % 2 == 1)
                ? prices.get(n / 2)
                : (prices.get(n / 2 - 1) + prices.get(n / 2)) / 2.0;

        Path outPath = resolveReportsPath("price_stats.txt");
        if (outPath == null) return;

        try (PrintWriter out = new PrintWriter(Files.newBufferedWriter(outPath, StandardCharsets.UTF_8))) {
            out.printf("Count: %d%n", n);
            out.printf("Min: $%.2f%n", min);
            out.printf("Max: $%.2f%n", max);
            out.printf("Average: $%.2f%n", avg);
            out.printf("Median: $%.2f%n", median);
        } catch (IOException e) {
            showError("Write Error", e.getMessage());
            return;
        }
        showInfo("Saved", "Saved stats:\n" + outPath.toString());
    }

    // -------------------------------------------------------------------------
    // HELPERS
    private String nowTs() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
    }

    private Path resolveReportsPath(String fileName) {
        try {
            Path baseDir = (currentCsvPath != null && Files.exists(currentCsvPath))
                    ? currentCsvPath.getParent()
                    : Paths.get(".").toAbsolutePath().normalize();

            Path reportsDir = baseDir.resolve("reports");
            Files.createDirectories(reportsDir);
            return reportsDir.resolve(fileName);
        } catch (IOException e) {
            showError("Create Folder Error", "Could not create reports folder:\n" + e.getMessage());
            return null;
        }
    }

    private boolean seenByTitleAuthor(List<Books> list, Books b) {
        for (Books x : list) {
            if (x.getTitle().equalsIgnoreCase(b.getTitle())
                    && x.getAuthor().equalsIgnoreCase(b.getAuthor())) {
                return true;
            }
        }
        return false;
    }

    private void showError(String title, String msg) {
        Alert a = new Alert(Alert.AlertType.ERROR);
        a.setTitle(title);
        a.setHeaderText(title);
        a.setContentText(msg);
        a.getDialogPane().getStylesheets().add(BootstrapFX.bootstrapFXStylesheet());
        a.showAndWait();
    }

    private void showInfo(String title, String msg) {
        Alert a = new Alert(Alert.AlertType.INFORMATION);
        a.setTitle(title);
        a.setHeaderText(title);
        a.setContentText(msg);
        a.getDialogPane().getStylesheets().add(BootstrapFX.bootstrapFXStylesheet());
        a.showAndWait();
    }

    // -------------------------------------------------------------------------
    public static void main(String[] args) {
        launch(args);
    }
}