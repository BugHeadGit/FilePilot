package filepilot;

import com.formdev.flatlaf.FlatLightLaf;
import java.awt.*;
import java.util.prefs.Preferences;
import javax.imageio.ImageIO;
import javax.swing.*;

public final class App {
    static Image logo;

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            FlatLightLaf.setup();
            UIManager.put("Component.arc", 8);
            UIManager.put("Button.arc", 8);
            try { logo = ImageIO.read(App.class.getResource("/logo.png")); }
            catch (Exception e) { throw new IllegalStateException(e); }
            var prefs = Preferences.userNodeForPackage(App.class);
            if (!prefs.getBoolean("welcomed", false)) {
                if (!welcome()) System.exit(0);
                prefs.putBoolean("welcomed", true);
            }
            new MainWindow().setVisible(true);
        });
    }

    private static boolean welcome() {
        var shortcut = new JCheckBox("Add a shortcut to the desktop", true);
        String[][] pages = {
            {"Welcome to File Pilot", "See, manage and clean the files on your PC."},
            {"Before you start", "Deleted files are removed permanently."},
            {"Setup", "Developed by Muhammad Al Farid Saputra"}};
        for (int i = 0; i < pages.length; ) {
            var panel = new JPanel(new GridLayout(0, 1, 0, 8));
            var title = new JLabel(pages[i][0]);
            title.setFont(title.getFont().deriveFont(Font.BOLD, 22f));
            panel.add(title);
            panel.add(new JLabel(pages[i][1]));
            if (i == 2) panel.add(shortcut);
            Object[] buttons = i == 0 ? new Object[]{"Next", "Cancel"}
                    : new Object[]{i == 2 ? "Finish" : "Next", "Back", "Cancel"};
            int c = JOptionPane.showOptionDialog(null, panel, "File Pilot Setup", JOptionPane.DEFAULT_OPTION,
                    JOptionPane.PLAIN_MESSAGE, new ImageIcon(logo.getScaledInstance(96, 96, Image.SCALE_SMOOTH)),
                    buttons, buttons[0]);
            if (c == 0) i++;
            else if (c == 1 && i > 0) i--;
            else return false;
        }
        if (shortcut.isSelected()) createShortcut();
        return true;
    }

    private static void createShortcut() {
        String exe = System.getProperty("jpackage.app-path");
        if (exe == null) return;
        try {
            var pb = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-Command",
                "$s=(New-Object -ComObject WScript.Shell).CreateShortcut((Join-Path ([Environment]::GetFolderPath('Desktop')) 'File Pilot.lnk'));"
                + "$s.TargetPath=$env:FP_EXE;$s.Save()");
            pb.environment().put("FP_EXE", exe);
            pb.redirectOutput(ProcessBuilder.Redirect.DISCARD).redirectError(ProcessBuilder.Redirect.DISCARD);
            if (pb.start().waitFor() != 0) throw new IllegalStateException();
        } catch (Exception e) {
            JOptionPane.showMessageDialog(null, "The desktop shortcut could not be created.");
        }
    }
}
