package ui;

import database.AdminAuthenticator;
import database.AdminAuthenticator.AuthenticatedUser;
import database.AdminAuthenticator.Role;
import database.BulkImportService;
import database.BulkImportService.ImportPreview;
import database.BulkImportService.ImportResult;
import database.BulkImportService.ImportType;
import database.BulkImportService.PreviewRow;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFileChooser;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingWorker;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableModel;

/** Admin-only interface for validated, transactional Excel imports. */
@SuppressWarnings("serial")
public final class BulkImportFrame extends JFrame {
    static { UiTheme.installDefaults(); }
    private final AdminAuthenticator authenticator;
    private final AuthenticatedUser user;
    private final BulkImportService service;
    private final JComboBox<ImportType> typeSelector = new JComboBox<>(ImportType.values());
    private final JTextField selectedFile = new JTextField();
    private final JLabel statusLabel = new JLabel("Choose an import type, download its template, then select a completed .xlsx file.");
    private final JButton templateButton = button("Download template", UiTheme.WHITE, UiTheme.NAVY);
    private final JButton browseButton = button("Browse Excel file", UiTheme.WHITE, UiTheme.NAVY);
    private final JButton validateButton = button("Validate data", UiTheme.BLUE, UiTheme.WHITE);
    private final JButton importButton = button("Confirm import", UiTheme.TURQUOISE, UiTheme.WHITE);
    private final JButton cancelButton = button("Cancel preview", UiTheme.WHITE, UiTheme.NAVY);
    private final JTable previewTable = new JTable();
    private ImportPreview preview;
    private Path workbookPath;
    private int workerGeneration;
    private boolean operationInProgress;

    public BulkImportFrame(AdminAuthenticator authenticator, AuthenticatedUser user) {
        super("Bulk Data Import");
        ProtectedSession.requireActive(authenticator, user);
        if (user.role() != Role.ADMIN) throw new SecurityException("Bulk import is available to Admin users only.");
        this.authenticator = authenticator;
        this.user = user;
        this.service = new BulkImportService(authenticator, user);
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(1050, 680));
        setSize(1280, 820);
        setLocationRelativeTo(null);
        getContentPane().setBackground(UiTheme.BACKGROUND);
        setLayout(new BorderLayout(0, 0));
        add(buildHeader(), BorderLayout.NORTH);
        add(buildContent(), BorderLayout.CENTER);
        wireEvents();
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent event) {
                if (operationInProgress) {
                    JOptionPane.showMessageDialog(BulkImportFrame.this,
                            "Wait for the current validation or import to finish before closing this screen.",
                            "Operation in progress", JOptionPane.INFORMATION_MESSAGE);
                } else {
                    dispose();
                }
            }
            @Override public void windowClosed(WindowEvent event) { clearPreview(); }
        });
        setPreviewModel((ImportType) typeSelector.getSelectedItem());
        updateButtons(false);
    }

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(UiTheme.NAVY);
        header.setBorder(BorderFactory.createEmptyBorder(22, 30, 22, 30));
        JPanel titleBlock = new JPanel();
        titleBlock.setOpaque(false);
        titleBlock.setLayout(new BoxLayout(titleBlock, BoxLayout.Y_AXIS));
        JLabel eyebrow = new JLabel("ADMINISTRATION  /  DATA MANAGEMENT");
        eyebrow.setForeground(UiTheme.TURQUOISE);
        eyebrow.setFont(new Font("Segoe UI", Font.BOLD, 11));
        JLabel title = new JLabel("Bulk Data Import");
        title.setForeground(UiTheme.WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 27));
        title.setBorder(BorderFactory.createEmptyBorder(5, 0, 3, 0));
        JLabel subtitle = new JLabel("Validate Excel workbooks before saving records to the attendance database.");
        subtitle.setForeground(UiTheme.WHITE);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        titleBlock.add(eyebrow); titleBlock.add(title); titleBlock.add(subtitle);
        header.add(titleBlock, BorderLayout.CENTER);
        return header;
    }

    private JPanel buildContent() {
        JPanel content = new JPanel(new BorderLayout(0, 15));
        content.setBackground(UiTheme.BACKGROUND);
        content.setBorder(BorderFactory.createEmptyBorder(20, 26, 20, 26));
        content.add(buildControls(), BorderLayout.NORTH);
        JPanel previewPanel = new JPanel(new BorderLayout(0, 8));
        previewPanel.setBackground(UiTheme.WHITE);
        previewPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.BORDER), BorderFactory.createEmptyBorder(14, 14, 14, 14)));
        JLabel previewTitle = new JLabel("Import preview");
        previewTitle.setFont(new Font("Segoe UI", Font.BOLD, 16));
        previewTitle.setForeground(UiTheme.NAVY);
        previewPanel.add(previewTitle, BorderLayout.NORTH);
        previewTable.setFillsViewportHeight(true);
        previewTable.setRowHeight(30);
        previewTable.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        UiTheme.styleTable(previewTable);
        previewTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        JScrollPane scroll = new JScrollPane(previewTable);
        scroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER));
        scroll.getViewport().setBackground(UiTheme.WHITE);
        previewPanel.add(scroll, BorderLayout.CENTER);
        content.add(previewPanel, BorderLayout.CENTER);
        content.add(buildFooter(), BorderLayout.SOUTH);
        return content;
    }

    private JPanel buildControls() {
        JPanel controls = new JPanel(new GridBagLayout());
        controls.setBackground(UiTheme.WHITE);
        controls.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.BORDER), BorderFactory.createEmptyBorder(14, 16, 12, 16)));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(3, 5, 6, 8); gbc.anchor = GridBagConstraints.WEST;
        gbc.gridx = 0; gbc.gridy = 0;
        JLabel typeLabel = label("DATA TYPE"); controls.add(typeLabel, gbc);
        gbc.gridx = 1; gbc.weightx = 1; gbc.fill = GridBagConstraints.HORIZONTAL;
        UiTheme.styleComboBox(typeSelector); typeSelector.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        controls.add(typeSelector, gbc);
        gbc.gridx = 2; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        controls.add(templateButton, gbc);
        gbc.gridx = 0; gbc.gridy = 1; gbc.weightx = 0;
        controls.add(label("EXCEL FILE"), gbc);
        gbc.gridx = 1; gbc.weightx = 1; gbc.fill = GridBagConstraints.HORIZONTAL;
        selectedFile.setEditable(false); selectedFile.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        UiTheme.styleTextComponent(selectedFile); selectedFile.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UiTheme.BORDER), BorderFactory.createEmptyBorder(8, 10, 8, 10)));
        controls.add(selectedFile, gbc);
        gbc.gridx = 2; gbc.weightx = 0; gbc.fill = GridBagConstraints.NONE;
        controls.add(browseButton, gbc);
        gbc.gridx = 0; gbc.gridy = 2; gbc.gridwidth = 3; gbc.fill = GridBagConstraints.HORIZONTAL;
        statusLabel.setForeground(UiTheme.SECONDARY_TEXT); statusLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        statusLabel.setBorder(BorderFactory.createEmptyBorder(5, 2, 0, 0));
        controls.add(statusLabel, gbc);
        return controls;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(12, 0));
        footer.setOpaque(false);
        statusLabel.setHorizontalAlignment(SwingConstants.LEFT);
        JPanel actions = new JPanel(); actions.setOpaque(false);
        actions.setLayout(new BoxLayout(actions, BoxLayout.X_AXIS));
        actions.add(cancelButton); actions.add(Box.createHorizontalStrut(8));
        actions.add(validateButton); actions.add(Box.createHorizontalStrut(8));
        actions.add(importButton);
        footer.add(actions, BorderLayout.EAST);
        return footer;
    }

    private void wireEvents() {
        typeSelector.addActionListener(event -> {
            clearPreview();
            setPreviewModel((ImportType) typeSelector.getSelectedItem());
        });
        templateButton.addActionListener(event -> saveTemplate());
        browseButton.addActionListener(event -> chooseWorkbook());
        validateButton.addActionListener(event -> validateWorkbook());
        importButton.addActionListener(event -> confirmImport());
        cancelButton.addActionListener(event -> clearPreview());
    }

    private void saveTemplate() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Save Excel template");
        chooser.setSelectedFile(Path.of(((ImportType) typeSelector.getSelectedItem()).templateFile()).toFile());
        chooser.setFileFilter(new FileNameExtensionFilter("Excel workbook (*.xlsx)", "xlsx"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path destination = ensureXlsx(chooser.getSelectedFile().toPath());
        try {
            service.writeTemplate((ImportType) typeSelector.getSelectedItem(), destination);
            statusLabel.setText("Template saved: " + destination.getFileName());
            statusLabel.setForeground(UiTheme.TEXT);
        } catch (IOException exception) {
            showError("Could not save the Excel template. " + safeMessage(exception));
        }
    }

    private void chooseWorkbook() {
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Select a completed Excel workbook");
        chooser.setFileFilter(new FileNameExtensionFilter("Excel workbook (*.xlsx)", "xlsx"));
        if (chooser.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            clearPreview();
            workbookPath = chooser.getSelectedFile().toPath();
            selectedFile.setText(workbookPath.getFileName().toString());
            statusLabel.setText("File selected. Choose Validate data to inspect every row before importing.");
            statusLabel.setForeground(UiTheme.SECONDARY_TEXT);
        }
    }

    private void validateWorkbook() {
        if (!isCurrentAdmin()) return;
        if (workbookPath == null) { showError("Choose an Excel workbook first."); return; }
        clearPreview();
        int generation = ++workerGeneration;
        ImportType selectedType = (ImportType) typeSelector.getSelectedItem();
        Path selectedPath = workbookPath;
        operationInProgress = true;
        updateButtons(true);
        statusLabel.setText("Reading workbook and checking rows...");
        statusLabel.setForeground(UiTheme.SECONDARY_TEXT);
        new SwingWorker<ImportPreview, Void>() {
            @Override protected ImportPreview doInBackground() throws Exception {
                return service.preview(selectedType, selectedPath);
            }
            @Override protected void done() {
                operationInProgress = false;
                if (generation != workerGeneration) { try { get().close(); } catch (Exception ignored) { } return; }
                try {
                    preview = get();
                    showPreview(preview);
                    statusLabel.setText(preview.validCount() + " valid row(s), " + preview.errorCount()
                            + " error(s), " + preview.warningCount() + " warning(s). "
                            + (preview.isImportable() ? "Review and confirm to save." : "Correct errors and validate again."));
                    statusLabel.setForeground(preview.errorCount() == 0 ? UiTheme.TEXT : UiTheme.DANGER);
                    updateButtons(false);
                } catch (Exception exception) {
                    updateButtons(false);
                    showError("Could not validate this workbook. " + safeMessage(exception));
                }
            }
        }.execute();
    }

    private void confirmImport() {
        if (!isCurrentAdmin()) return;
        if (preview == null || !preview.isImportable()) return;
        int choice = JOptionPane.showConfirmDialog(this,
                "Import " + preview.validCount() + " " + preview.type().label().toLowerCase()
                        + " row(s)? The operation is atomic; no rows are saved if an insert fails.",
                "Confirm bulk import", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (choice != JOptionPane.YES_OPTION) return;
        int generation = ++workerGeneration;
        operationInProgress = true;
        updateButtons(true);
        statusLabel.setText("Importing rows safely..."); statusLabel.setForeground(UiTheme.SECONDARY_TEXT);
        ImportPreview confirmed = preview;
        new SwingWorker<ImportResult, Void>() {
            @Override protected ImportResult doInBackground() throws Exception { return service.importConfirmed(confirmed); }
            @Override protected void done() {
                operationInProgress = false;
                if (generation != workerGeneration) return;
                try {
                    ImportResult result = get();
                    preview = null;
                    setPreviewModel((ImportType) typeSelector.getSelectedItem());
                    statusLabel.setText("Import complete: " + result.importedRows() + " row(s) saved.");
                    statusLabel.setForeground(UiTheme.TEXT);
                    updateButtons(false);
                    JOptionPane.showMessageDialog(BulkImportFrame.this,
                            "Import completed successfully.\nRows imported: " + result.importedRows(),
                            "Import summary", JOptionPane.INFORMATION_MESSAGE);
                } catch (Exception exception) {
                    updateButtons(false);
                    showError("Import failed; the database transaction was rolled back. " + safeMessage(exception));
                }
            }
        }.execute();
    }

    private void showPreview(ImportPreview result) {
        ImportType type = result.type();
        List<String> columns = new ArrayList<>(); columns.add("Excel row"); columns.addAll(type.headers().subList(0,
                type == ImportType.TEACHERS ? 5 : type.headers().size())); columns.add("Validation results");
        DefaultTableModel model = new DefaultTableModel(columns.toArray(), 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        for (PreviewRow row : result.rows()) {
            List<Object> data = new ArrayList<>(); data.add(row.spreadsheetRow()); data.addAll(row.values());
            List<String> issues = new ArrayList<>();
            row.errors().forEach(error -> issues.add("ERROR: " + error));
            row.warnings().forEach(warning -> issues.add("Warning: " + warning));
            data.add(String.join("  |  ", issues)); model.addRow(data.toArray());
        }
        for (String error : result.globalErrors()) {
            Object[] data = new Object[columns.size()]; data[0] = "-"; data[data.length - 1] = "ERROR: " + error;
            model.addRow(data);
        }
        previewTable.setModel(model);
        UiTheme.styleTable(previewTable);
        previewTable.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        previewTable.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
        for (int column = 0; column < previewTable.getColumnCount(); column++)
            previewTable.getColumnModel().getColumn(column).setPreferredWidth(column == previewTable.getColumnCount() - 1 ? 420 : 160);
    }

    private void setPreviewModel(ImportType type) {
        if (type == null) return;
        List<String> columns = new ArrayList<>(); columns.add("Excel row");
        columns.addAll(type.headers().subList(0, type == ImportType.TEACHERS ? 5 : type.headers().size()));
        columns.add("Validation results");
        previewTable.setModel(new DefaultTableModel(columns.toArray(), 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        });
        UiTheme.styleTable(previewTable);
    }

    private void clearPreview() {
        workerGeneration++;
        if (preview != null) preview.close();
        preview = null;
        setPreviewModel((ImportType) typeSelector.getSelectedItem());
        updateButtons(false);
        if (workbookPath != null) statusLabel.setText("Preview cleared. Validate the selected workbook to review it again.");
    }

    private void updateButtons(boolean busy) {
        boolean admin = isCurrentAdmin();
        typeSelector.setEnabled(!busy && admin); templateButton.setEnabled(!busy && admin);
        browseButton.setEnabled(!busy && admin); validateButton.setEnabled(!busy && admin && workbookPath != null);
        cancelButton.setEnabled(!busy && preview != null);
        importButton.setEnabled(!busy && admin && preview != null && preview.isImportable());
    }

    private boolean isCurrentAdmin() {
        return authenticator != null && user != null && authenticator.isAuthenticated(user) && user.role() == Role.ADMIN;
    }

    private void showError(String message) {
        statusLabel.setText(message); statusLabel.setForeground(UiTheme.DANGER);
        JOptionPane.showMessageDialog(this, message, "Bulk import", JOptionPane.ERROR_MESSAGE);
    }

    private static JLabel label(String text) {
        JLabel label = new JLabel(text); label.setForeground(UiTheme.SECONDARY_TEXT);
        label.setFont(new Font("Segoe UI", Font.BOLD, 10)); return label;
    }

    private static JButton button(String text, Color background, Color foreground) {
        JButton button = new JButton(text); button.setFont(new Font("Segoe UI", Font.BOLD, 12));
        button.setBorder(BorderFactory.createEmptyBorder(9, 13, 9, 13));
        UiTheme.styleButton(button, background, foreground); return button;
    }

    private static Path ensureXlsx(Path path) {
        return path.getFileName().toString().toLowerCase().endsWith(".xlsx") ? path : Path.of(path + ".xlsx");
    }

    private static String safeMessage(Exception exception) {
        Throwable cause = exception;
        while (cause.getCause() != null && (cause.getMessage() == null || cause.getMessage().isBlank())) cause = cause.getCause();
        String message = cause.getMessage();
        if (message == null || message.isBlank()) return "Please check the file and try again.";
        // Import exceptions are designed not to include cell contents or password values.
        return message;
    }
}
