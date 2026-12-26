package filepilot;

import java.awt.*;
import java.awt.event.*;
import java.io.File;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;
import java.util.regex.Pattern;
import javax.swing.*;
import javax.swing.filechooser.FileSystemView;
import javax.swing.table.*;

final class MainWindow extends JFrame {
    private static final String PC = "This PC", SCAN = "Scan";
    private record Item(File file, String name, long date, String type, long size, boolean junk, Icon icon) {}

    private final List<Item> items = new ArrayList<>();
    private final AbstractTableModel model = new AbstractTableModel() {
        final String[] cols = {"Name", "Date modified", "Type", "Size", "Location"};
        public int getRowCount() { return items.size(); }
        public int getColumnCount() { return cols.length; }
        public String getColumnName(int c) { return cols[c]; }
        public Class<?> getColumnClass(int c) { return c == 1 || c == 3 ? Long.class : String.class; }
        public Object getValueAt(int r, int c) {
            Item i = items.get(r);
            return switch (c) {
                case 0 -> i.name; case 1 -> i.date; case 2 -> i.type; case 3 -> i.size;
                default -> i.file.getParent();
            };
        }
    };
    private final JTable table = new JTable(model);
    private final TableRowSorter<AbstractTableModel> sorter = new TableRowSorter<>(model);
    private final CardLayout cards = new CardLayout();
    private final JPanel center = new JPanel(cards), drives = new JPanel();
    private final JTextField address = new JTextField(), search = new JTextField(18);
    private final JLabel status = new JLabel(" ");
    private final Deque<String> back = new ArrayDeque<>(), forward = new ArrayDeque<>();
    private final List<JButton> actions = new ArrayList<>();
    private String location = PC, scanRoot = System.getenv().getOrDefault("SystemDrive", "C:") + "\\";
    private int ticket;
    private boolean busy;

    MainWindow() {
        super("File Pilot");
        setIconImage(App.logo);
        setSize(1120, 700);
        setMinimumSize(new Dimension(860, 520));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        var nav = new JPanel(new BorderLayout(6, 0));
        var arrows = new JToolBar();
        arrows.add(button("Back", () -> history(back, forward)));
        arrows.add(button("Forward", () -> history(forward, back)));
        arrows.add(button("Up", this::up));
        nav.add(arrows, BorderLayout.WEST);
        nav.add(address);
        search.putClientProperty("JTextField.placeholderText", "Search this view");
        nav.add(search, BorderLayout.EAST);
        address.addActionListener(e -> go(address.getText().trim()));
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            public void insertUpdate(javax.swing.event.DocumentEvent e) { filter(); }
            public void removeUpdate(javax.swing.event.DocumentEvent e) { filter(); }
            public void changedUpdate(javax.swing.event.DocumentEvent e) { filter(); }
        });
        var commands = new JToolBar();
        for (var a : List.of(button("Open", this::open), button("Rename", this::rename), button("Move to", this::moveTo),
                button("Delete", this::delete), button("Properties", this::properties))) {
            commands.add(a);
            actions.add(a);
        }
        commands.add(button("Refresh", this::reload));
        var top = new JPanel(new GridLayout(0, 1, 0, 6));
        top.setBorder(BorderFactory.createEmptyBorder(8, 8, 4, 8));
        top.add(nav);
        top.add(commands);
        add(top, BorderLayout.NORTH);

        var side = new JPanel(new GridLayout(0, 1, 0, 2));
        side.add(side(PC, PC));
        side.add(side(SCAN, SCAN));
        String home = System.getProperty("user.home");
        for (String n : new String[]{"Desktop", "Documents", "Downloads", "Pictures"}) side.add(side(n, home + "\\" + n));
        for (File d : File.listRoots()) side.add(side("Disk " + d.getPath().substring(0, 2), d.getPath()));
        var holder = new JPanel(new BorderLayout());
        holder.setBorder(BorderFactory.createEmptyBorder(4, 8, 4, 8));
        holder.add(side, BorderLayout.NORTH);
        add(new JScrollPane(holder), BorderLayout.WEST);

        table.setRowSorter(sorter);
        table.setRowHeight(30);
        table.setShowGrid(false);
        table.setAutoCreateColumnsFromModel(false);
        table.getColumnModel().getColumn(0).setPreferredWidth(300);
        table.getColumnModel().getColumn(4).setPreferredWidth(260);
        var renderer = new DefaultTableCellRenderer() {
            public Component getTableCellRendererComponent(JTable t, Object v, boolean sel, boolean foc, int r, int c) {
                super.getTableCellRendererComponent(t, v, sel, false, r, c);
                Item i = items.get(t.convertRowIndexToModel(r));
                int col = t.convertColumnIndexToModel(c);
                setIcon(col == 0 ? mark(i) : null);
                if (col == 1) setText(new SimpleDateFormat("yyyy-MM-dd HH:mm").format(new Date(i.date)));
                if (col == 3) setText(i.size < 0 ? "" : bytes(i.size));
                return this;
            }
        };
        table.setDefaultRenderer(String.class, renderer);
        table.setDefaultRenderer(Long.class, renderer);
        table.addMouseListener(new MouseAdapter() {
            public void mouseClicked(MouseEvent e) { if (e.getClickCount() == 2) open(); }
        });
        table.getInputMap().put(KeyStroke.getKeyStroke("DELETE"), "del");
        table.getActionMap().put("del", new AbstractAction() {
            public void actionPerformed(ActionEvent e) { delete(); }
        });
        drives.setLayout(new BoxLayout(drives, BoxLayout.Y_AXIS));
        var pc = new JPanel(new BorderLayout());
        pc.add(drives, BorderLayout.NORTH);
        center.add(new JScrollPane(pc), PC);
        center.add(new JScrollPane(table), "files");
        add(center);
        status.setBorder(BorderFactory.createEmptyBorder(4, 10, 6, 10));
        add(status, BorderLayout.SOUTH);
        show(PC);
    }

    private static JButton button(String text, Runnable r) {
        var b = new JButton(text);
        b.addActionListener(e -> r.run());
        return b;
    }
    private JButton side(String text, String target) {
        var b = button(text, () -> go(target));
        b.setHorizontalAlignment(SwingConstants.LEFT);
        b.setPreferredSize(new Dimension(150, 32));
        b.putClientProperty("JButton.buttonType", "toolBarButton");
        return b;
    }
    private static Icon mark(Item i) {
        if (!i.junk) return i.icon;
        return new Icon() {
            public int getIconWidth() { return 28; }
            public int getIconHeight() { return 16; }
            public void paintIcon(Component c, Graphics g, int x, int y) {
                var g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0xD13438));
                g2.fillOval(x, y + 4, 9, 9);
                g2.dispose();
                if (i.icon != null) i.icon.paintIcon(c, g, x + 12, y);
            }
        };
    }
    private static String bytes(long n) {
        String[] u = {"B", "KB", "MB", "GB", "TB"};
        double v = n;
        int i = 0;
        while (v >= 1024 && i < u.length - 1) { v /= 1024; i++; }
        return String.format(Locale.US, i == 0 ? "%.0f %s" : "%.1f %s", v, u[i]);
    }
    private static boolean junk(File f) {
        String p = f.getAbsolutePath().toLowerCase(Locale.ROOT);
        for (String s : new String[]{"\\windows\\temp\\", "\\appdata\\local\\temp\\", "\\$recycle.bin\\",
                "\\softwaredistribution\\download\\", "\\crashdumps\\", "\\user data\\default\\cache\\"})
            if (p.contains(s)) return true;
        return f.isFile() && (p.endsWith(".tmp") || p.endsWith(".dmp") || p.endsWith(".chk"));
    }
    private static Item item(File f, long size, boolean junk) {
        var v = FileSystemView.getFileSystemView();
        return new Item(f, f.getName(), f.lastModified(), v.getSystemTypeDescription(f), size, junk, v.getSystemIcon(f));
    }

    private void go(String target) {
        if (busy || target.equals(location)) return;
        if (!target.equals(PC) && !target.equals(SCAN) && !new File(target).isDirectory()) {
            status.setText("Folder not found");
            return;
        }
        back.push(location);
        forward.clear();
        show(target);
    }
    private void history(Deque<String> from, Deque<String> to) {
        if (busy || from.isEmpty()) return;
        to.push(location);
        show(from.pop());
    }
    private void up() {
        if (location.equals(PC)) return;
        String parent = location.equals(SCAN) ? null : new File(location).getParent();
        go(parent == null ? PC : parent);
    }
    private void reload() { if (!busy) show(location); }
    private void filter() {
        sorter.setRowFilter(RowFilter.regexFilter("(?i)" + Pattern.quote(search.getText()), 0));
    }

    private void show(String target) {
        location = target;
        address.setText(target);
        search.setText("");
        items.clear();
        model.fireTableDataChanged();
        int mine = ++ticket;
        actions.forEach(a -> a.setEnabled(!target.equals(PC)));
        cards.show(center, target.equals(PC) ? PC : "files");
        if (target.equals(PC)) { showDrives(); return; }
        boolean scan = target.equals(SCAN);
        busy = scan;
        status.setText(scan ? "Scanning " + scanRoot + " ..." : "Loading...");
        Thread.ofVirtual().start(() -> {
            var found = new ArrayList<Item>();
            String error = null;
            try {
                if (scan) {
                    Engine.scan(scanRoot, a -> {
                        File f = new File(a[2]);
                        found.add(item(f, Long.parseLong(a[1]), a[0].equals("J")));
                    });
                } else {
                    File[] list = new File(target).listFiles();
                    if (list == null) error = "Access denied";
                    else for (File f : list) found.add(item(f, f.isFile() ? f.length() : -1, junk(f)));
                }
            } catch (Exception e) { error = e.getMessage(); }
            String message = error;
            SwingUtilities.invokeLater(() -> {
                if (mine != ticket) return;
                busy = false;
                found.sort(Comparator.comparing((Item i) -> !i.file.isDirectory()).thenComparing(i -> i.name.toLowerCase()));
                items.addAll(found);
                model.fireTableDataChanged();
                long total = found.stream().filter(i -> i.junk).mapToLong(i -> Math.max(0, i.size)).sum();
                status.setText(message != null ? message : found.size() + " items" + (scan ? ", junk: " + bytes(total) : ""));
            });
        });
    }

    private void showDrives() {
        drives.removeAll();
        for (File d : File.listRoots()) {
            long total = d.getTotalSpace(), free = d.getFreeSpace();
            if (total <= 0) continue;
            int used = (int) Math.round((total - free) * 100.0 / total);
            var bar = new JProgressBar(0, 100);
            bar.setValue(used);
            bar.setForeground(new Color(used >= 90 ? 0xD13438 : 0x0067C0));
            var text = new JPanel(new GridLayout(0, 1, 0, 4));
            text.add(new JLabel(FileSystemView.getFileSystemView().getSystemDisplayName(d)));
            text.add(bar);
            text.add(new JLabel(bytes(free) + " free of " + bytes(total) + (used >= 90 ? "  (almost full)" : "")));
            var buttons = new JPanel();
            buttons.add(button("Open", () -> go(d.getPath())));
            buttons.add(button("Scan", () -> { scanRoot = d.getPath(); go(SCAN); }));
            var card = new JPanel(new BorderLayout(16, 0));
            card.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));
            card.add(text);
            card.add(buttons, BorderLayout.EAST);
            drives.add(card);
        }
        drives.revalidate();
        drives.repaint();
        status.setText("Ready");
    }

    private List<Item> selected() {
        return Arrays.stream(table.getSelectedRows()).mapToObj(r -> items.get(table.convertRowIndexToModel(r))).toList();
    }
    private boolean blocked(List<Item> s) {
        if (s.stream().noneMatch(i -> Engine.isProtected(i.file))) return false;
        JOptionPane.showMessageDialog(this, "This is a protected system item.");
        return true;
    }
    private void open() {
        var s = selected();
        if (busy || s.size() != 1) return;
        File f = s.getFirst().file;
        if (f.isDirectory()) go(f.getAbsolutePath());
        else try { Desktop.getDesktop().open(f); }
        catch (Exception e) { status.setText("Cannot open this file"); }
    }
    private void rename() {
        var s = selected();
        if (busy || s.size() != 1 || blocked(s)) return;
        File f = s.getFirst().file;
        String n = JOptionPane.showInputDialog(this, "New name", f.getName());
        if (n == null || n.isBlank()) return;
        if (n.matches(".*[\\\\/:*?\"<>|].*") || n.equals("..")) { status.setText("Invalid name"); return; }
        move(f, new File(f.getParentFile(), n));
        reload();
    }
    private void moveTo() {
        var s = selected();
        if (busy || s.isEmpty() || blocked(s)) return;
        var chooser = new JFileChooser();
        chooser.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        if (chooser.showDialog(this, "Move here") != JFileChooser.APPROVE_OPTION) return;
        for (Item i : s) move(i.file, new File(chooser.getSelectedFile(), i.file.getName()));
        reload();
    }
    private void move(File from, File to) {
        try { Files.move(from.toPath(), to.toPath()); }
        catch (Exception e) {
            JOptionPane.showMessageDialog(this, "Could not move or rename " + from.getName()
                    + ". The name may already exist, the item is in use, or it is a folder on another drive.");
        }
    }
    private void delete() {
        var s = selected();
        if (busy || s.isEmpty()) return;
        String what = s.size() == 1 ? s.getFirst().name : s.size() + " items";
        Object[] o = {"Delete permanently", "Cancel"};
        if (JOptionPane.showOptionDialog(this, "Permanently delete " + what + "? This cannot be undone.", "Delete",
                JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, o, o[1]) != 0) return;
        busy = true;
        status.setText("Deleting...");
        var paths = s.stream().map(i -> i.file.getAbsolutePath()).toList();
        Thread.ofVirtual().start(() -> {
            String error = null;
            try {
                int failed = Engine.delete(paths);
                if (failed > 0) error = failed + " items could not be fully deleted (protected, in use or access denied).";
            } catch (Exception e) { error = e.getMessage(); }
            String message = error;
            SwingUtilities.invokeLater(() -> {
                busy = false;
                reload();
                if (message != null) JOptionPane.showMessageDialog(this, message);
            });
        });
    }
    private void properties() {
        var s = selected();
        if (s.size() != 1) return;
        Item i = s.getFirst();
        var text = new JTextArea("Name: " + i.name + "\nType: " + i.type + "\nPath: " + i.file.getAbsolutePath()
                + (i.size < 0 ? "" : "\nSize: " + bytes(i.size)));
        text.setEditable(false);
        JOptionPane.showMessageDialog(this, text, "Properties", JOptionPane.PLAIN_MESSAGE);
    }
}
