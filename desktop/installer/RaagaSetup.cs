// Raaga Desktop Setup & Uninstaller (.NET Framework 4.8 WPF — compiled cleanly with C# 5 csc.exe)
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Security.Principal;
using System.Text;
using System.Threading;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Media.Effects;
using System.Windows.Shapes;
using Microsoft.Win32;

namespace RaagaSetup
{
    public static class Program
    {
        public const string AppName = "Raaga";
        public const string Publisher = "Astrionix";
        public const string UninstallKeyName = "Raaga";
        public const string LegacyUpgradeCode = "8f3c1d24-6a2b-4f5e-9c17-2b8d54e0a913";

        [STAThread]
        public static int Main(string[] args)
        {
            var opts = CliOptions.Parse(args);
            if (opts.Silent)
            {
#if UNINSTALLER
                try
                {
                    UninstallerEngine.Run(opts.InstallDir, opts.KeepUserData, null);
                    return 0;
                }
                catch (Exception ex)
                {
                    try { File.WriteAllText(System.IO.Path.Combine(System.IO.Path.GetTempPath(), "raaga-setup.log"), ex.ToString()); } catch { }
                    return 1;
                }
#else
                try
                {
                    InstallerEngine.Run(opts.InstallDir, opts.DesktopShortcut, opts.LaunchAfter, opts.Silent, null);
                    return 0;
                }
                catch (Exception ex)
                {
                    try { File.WriteAllText(System.IO.Path.Combine(System.IO.Path.GetTempPath(), "raaga-setup.log"), ex.ToString()); } catch { }
                    return 1;
                }
#endif
            }

            var app = new Application();
            app.ShutdownMode = ShutdownMode.OnMainWindowClose;
#if UNINSTALLER
            var win = new SetupWindow(true, opts);
#else
            var win = new SetupWindow(false, opts);
#endif
            app.MainWindow = win;
            app.Run(win);
            return 0;
        }

        public static string ReadAppVersion()
        {
            Assembly asm = Assembly.GetExecutingAssembly();
            object[] attrs = asm.GetCustomAttributes(typeof(AssemblyInformationalVersionAttribute), false);
            if (attrs != null && attrs.Length > 0)
            {
                string v = ((AssemblyInformationalVersionAttribute)attrs[0]).InformationalVersion;
                if (!string.IsNullOrEmpty(v)) return v;
            }
            Version ver = asm.GetName().Version;
            return ver != null ? string.Format("{0}.{1}.{2}", ver.Major, ver.Minor, ver.Build) : "2.1.6";
        }
    }

    internal sealed class CliOptions
    {
        public bool Silent;
        public bool LaunchAfter = true;
        public bool DesktopShortcut = true;
        public bool KeepUserData = true;
        public string InstallDir = ResolveDefaultInstallDir();

        public static CliOptions Parse(string[] args)
        {
            var o = new CliOptions();
            if (args == null) return o;
            for (int i = 0; i < args.Length; i++)
            {
                string a = args[i] ?? "";
                string low = a.ToLowerInvariant();
                if (low == "/s" || low == "-s" || low == "--silent" || low == "--quiet" || low == "/quiet" || low == "/qn")
                {
                    o.Silent = true;
                    o.LaunchAfter = false;
                }
                else if (low == "--launch")
                {
                    o.LaunchAfter = true;
                }
                else if (low == "--no-launch")
                {
                    o.LaunchAfter = false;
                }
                else if (low == "--no-shortcut")
                {
                    o.DesktopShortcut = false;
                }
                else if (low == "--purge-data")
                {
                    o.KeepUserData = false;
                }
                else if (low.StartsWith("--dir="))
                {
                    string v = a.Substring(6).Trim().Trim('"');
                    if (!string.IsNullOrEmpty(v)) o.InstallDir = v;
                }
            }
            return o;
        }

        public static string ResolveDefaultInstallDir()
        {
            try
            {
                using (RegistryKey k = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\" + Program.UninstallKeyName))
                {
                    if (k != null)
                    {
                        string loc = k.GetValue("InstallLocation") as string;
                        if (!string.IsNullOrEmpty(loc)) return loc;
                    }
                }
            }
            catch { }

#if UNINSTALLER
            try
            {
                string selfDir = System.IO.Path.GetDirectoryName(Assembly.GetExecutingAssembly().Location);
                if (!string.IsNullOrEmpty(selfDir)) return selfDir;
            }
            catch { }
#endif
            return System.IO.Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                Program.AppName
            );
        }
    }

    internal static class ProcessHelper
    {
        public static void StopRunningRaaga(Action<string> report)
        {
            if (report != null) report("Closing running Raaga instances...");
            for (int round = 0; round < 3; round++)
            {
                Process[] list = Process.GetProcessesByName("Raaga");
                if (list.Length == 0) break;
                foreach (Process p in list)
                {
                    try
                    {
                        if (!p.HasExited)
                        {
                            if (round == 0)
                            {
                                p.CloseMainWindow();
                                if (!p.WaitForExit(1000))
                                {
                                    p.Kill();
                                    p.WaitForExit(4000);
                                }
                            }
                            else
                            {
                                p.Kill();
                                p.WaitForExit(4000);
                            }
                        }
                    }
                    catch { }
                    finally
                    {
                        try { p.Dispose(); } catch { }
                    }
                }
                Thread.Sleep(350);
            }
        }

        public static void UninstallLegacyMsiIfPresent(Action<string> report)
        {
            try
            {
                using (RegistryKey root = Registry.CurrentUser.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Uninstall"))
                {
                    if (root == null) return;
                    string[] names = root.GetSubKeyNames();
                    foreach (string name in names)
                    {
                        if (!name.StartsWith("{")) continue;
                        using (RegistryKey sub = root.OpenSubKey(name))
                        {
                            if (sub == null) continue;
                            string disp = sub.GetValue("DisplayName") as string;
                            string pub = sub.GetValue("Publisher") as string;
                            if (string.Equals(disp, Program.AppName, StringComparison.OrdinalIgnoreCase) &&
                                (string.IsNullOrEmpty(pub) || string.Equals(pub, Program.Publisher, StringComparison.OrdinalIgnoreCase) || pub.IndexOf("Raaga", StringComparison.OrdinalIgnoreCase) >= 0))
                            {
                                if (report != null) report("Upgrading previous MSI installation...");
                                var psi = new ProcessStartInfo("msiexec.exe", string.Format("/x {0} /qn /norestart", name));
                                psi.CreateNoWindow = true;
                                psi.UseShellExecute = false;
                                using (Process p = Process.Start(psi))
                                {
                                    if (p != null) p.WaitForExit(60000);
                                }
                            }
                        }
                    }
                }
            }
            catch { }
        }
    }

    internal static class ShortcutHelper
    {
        public static void CreateShortcut(string linkPath, string targetPath, string workingDir, string description, string iconPath)
        {
            try
            {
                string parent = System.IO.Path.GetDirectoryName(linkPath);
                if (!string.IsNullOrEmpty(parent) && !Directory.Exists(parent))
                    Directory.CreateDirectory(parent);

                Type shellType = Type.GetTypeFromProgID("WScript.Shell");
                if (shellType == null) return;
                object shell = Activator.CreateInstance(shellType);
                object link = shellType.InvokeMember("CreateShortcut", BindingFlags.InvokeMethod, null, shell, new object[] { linkPath });
                Type linkType = link.GetType();
                linkType.InvokeMember("TargetPath", BindingFlags.SetProperty, null, link, new object[] { targetPath });
                linkType.InvokeMember("WorkingDirectory", BindingFlags.SetProperty, null, link, new object[] { workingDir });
                linkType.InvokeMember("Description", BindingFlags.SetProperty, null, link, new object[] { description });
                if (!string.IsNullOrEmpty(iconPath) && File.Exists(iconPath))
                {
                    linkType.InvokeMember("IconLocation", BindingFlags.SetProperty, null, link, new object[] { iconPath + ",0" });
                }
                linkType.InvokeMember("Save", BindingFlags.InvokeMethod, null, link, null);
            }
            catch { }
        }

        public static string StartMenuShortcutPath()
        {
            return System.IO.Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.Programs),
                Program.AppName + ".lnk"
            );
        }

        public static string DesktopShortcutPath()
        {
            return System.IO.Path.Combine(
                Environment.GetFolderPath(Environment.SpecialFolder.DesktopDirectory),
                Program.AppName + ".lnk"
            );
        }
    }

#if !UNINSTALLER
    internal static class InstallerEngine
    {
        public static void Run(
            string installDir,
            bool desktopShortcut,
            bool launchAfter,
            bool silent,
            Action<double, string> onProgress)
        {
            Action<string> status = delegate(string msg)
            {
                if (onProgress != null) onProgress(-1.0, msg);
            };

            if (onProgress != null) onProgress(0.05, "Preparing installation...");
            ProcessHelper.StopRunningRaaga(status);
            ProcessHelper.UninstallLegacyMsiIfPresent(status);

            if (!Directory.Exists(installDir))
            {
                Directory.CreateDirectory(installDir);
            }
            else
            {
                // Clean legacy portable runtime layout when upgrading in-place (preserves %APPDATA%/%LOCALAPPDATA%\Raaga)
                string[] legacyDirs = new string[] { "lib", "jre", "resources" };
                foreach (string d in legacyDirs)
                {
                    string p = System.IO.Path.Combine(installDir, d);
                    try { if (Directory.Exists(p)) Directory.Delete(p, true); } catch { }
                }
                try
                {
                    string legacyBat = System.IO.Path.Combine(installDir, "Raaga.bat");
                    if (File.Exists(legacyBat)) File.Delete(legacyBat);
                }
                catch { }
            }

            if (onProgress != null) onProgress(0.14, "Extracting application files...");
            Assembly asm = Assembly.GetExecutingAssembly();
            using (Stream payloadStream = asm.GetManifestResourceStream("payload.zip"))
            {
                if (payloadStream == null)
                    throw new InvalidOperationException("Embedded payload.zip not found.");

                using (var archive = new ZipArchive(payloadStream, ZipArchiveMode.Read))
                {
                    int total = Math.Max(archive.Entries.Count, 1);
                    int done = 0;
                    string fullDestRoot = System.IO.Path.GetFullPath(installDir);
                    if (!fullDestRoot.EndsWith(System.IO.Path.DirectorySeparatorChar.ToString()))
                        fullDestRoot += System.IO.Path.DirectorySeparatorChar;

                    foreach (ZipArchiveEntry entry in archive.Entries)
                    {
                        string relPath = entry.FullName.Replace('/', System.IO.Path.DirectorySeparatorChar);
                        string target = System.IO.Path.GetFullPath(System.IO.Path.Combine(installDir, relPath));
                        if (!target.StartsWith(fullDestRoot, StringComparison.OrdinalIgnoreCase))
                            continue;

                        if (string.IsNullOrEmpty(entry.Name))
                        {
                            Directory.CreateDirectory(target);
                        }
                        else
                        {
                            string dir = System.IO.Path.GetDirectoryName(target);
                            if (!string.IsNullOrEmpty(dir)) Directory.CreateDirectory(dir);
                            for (int attempt = 0; attempt < 6; attempt++)
                            {
                                try
                                {
                                    using (Stream inS = entry.Open())
                                    using (FileStream outS = new FileStream(target, FileMode.Create, FileAccess.Write, FileShare.None))
                                    {
                                        inS.CopyTo(outS);
                                    }
                                    break;
                                }
                                catch (IOException)
                                {
                                    if (attempt == 5) throw;
                                    Thread.Sleep(250 * (attempt + 1));
                                }
                            }
                        }
                        done++;
                        if (onProgress != null && (done % 4 == 0 || done == total))
                        {
                            double p = 0.14 + 0.70 * ((double)done / total);
                            onProgress(p, string.Format("Installing ({0}/{1})...", done, total));
                        }
                    }
                }
            }

            if (onProgress != null) onProgress(0.86, "Installing uninstaller...");
            string uninstallerPath = System.IO.Path.Combine(installDir, "Uninstall Raaga.exe");
            using (Stream uninstStream = asm.GetManifestResourceStream("Uninstall Raaga.exe"))
            {
                if (uninstStream != null)
                {
                    using (FileStream outS = new FileStream(uninstallerPath, FileMode.Create, FileAccess.Write, FileShare.None))
                    {
                        uninstStream.CopyTo(outS);
                    }
                }
            }

            if (onProgress != null) onProgress(0.92, "Creating shortcuts & registering...");
            string exePath = System.IO.Path.Combine(installDir, "Raaga.exe");
            ShortcutHelper.CreateShortcut(
                ShortcutHelper.StartMenuShortcutPath(),
                exePath,
                installDir,
                "Raaga Desktop Music Player",
                exePath
            );
            if (desktopShortcut)
            {
                ShortcutHelper.CreateShortcut(
                    ShortcutHelper.DesktopShortcutPath(),
                    exePath,
                    installDir,
                    "Raaga Desktop Music Player",
                    exePath
                );
            }

            WriteUninstallRegistry(installDir, exePath, uninstallerPath);
            if (onProgress != null) onProgress(1.0, "Raaga is ready.");

            if (launchAfter && File.Exists(exePath))
            {
                try
                {
                    var psi = new ProcessStartInfo(exePath);
                    psi.WorkingDirectory = installDir;
                    psi.UseShellExecute = true;
                    Process.Start(psi);
                }
                catch { }
            }
        }

        private static void WriteUninstallRegistry(string installDir, string exePath, string uninstallerPath)
        {
            long bytes = 0;
            try
            {
                DirectoryInfo di = new DirectoryInfo(installDir);
                foreach (FileInfo fi in di.GetFiles("*", SearchOption.AllDirectories))
                {
                    bytes += fi.Length;
                }
            }
            catch { }

            using (RegistryKey k = Registry.CurrentUser.CreateSubKey(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\" + Program.UninstallKeyName))
            {
                if (k == null) return;
                string ver = Program.ReadAppVersion();
                k.SetValue("DisplayName", Program.AppName);
                k.SetValue("DisplayVersion", ver);
                k.SetValue("Publisher", Program.Publisher);
                k.SetValue("DisplayIcon", exePath + ",0");
                k.SetValue("InstallLocation", installDir);
                k.SetValue("UninstallString", "\"" + uninstallerPath + "\"");
                k.SetValue("QuietUninstallString", "\"" + uninstallerPath + "\" /S");
                k.SetValue("EstimatedSize", (int)Math.Max(1, bytes / 1024L), RegistryValueKind.DWord);
                k.SetValue("NoModify", 1, RegistryValueKind.DWord);
                k.SetValue("NoRepair", 1, RegistryValueKind.DWord);
            }
        }
    }
#endif

    internal static class UninstallerEngine
    {
        public static void Run(string installDir, bool keepUserData, Action<double, string> onProgress)
        {
            if (onProgress != null) onProgress(0.15, "Closing running Raaga instances...");
            ProcessHelper.StopRunningRaaga(null);

            if (onProgress != null) onProgress(0.35, "Removing shortcuts...");
            TryDeleteFile(ShortcutHelper.StartMenuShortcutPath());
            TryDeleteFile(ShortcutHelper.DesktopShortcutPath());

            if (onProgress != null) onProgress(0.50, "Removing registry entry...");
            try
            {
                Registry.CurrentUser.DeleteSubKeyTree(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\" + Program.UninstallKeyName, false);
            }
            catch { }

            if (!keepUserData)
            {
                if (onProgress != null) onProgress(0.68, "Removing local cache & data...");
                TryDeleteDirectory(System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), Program.AppName));
                string localDataDir = System.IO.Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), Program.AppName);
                if (!string.Equals(localDataDir.TrimEnd('\\'), (installDir ?? "").TrimEnd('\\'), StringComparison.OrdinalIgnoreCase))
                {
                    TryDeleteDirectory(localDataDir);
                }
            }

            if (onProgress != null) onProgress(0.85, "Cleaning installation folder...");
            if (!string.IsNullOrEmpty(installDir) && Directory.Exists(installDir))
            {
                string selfName = "Uninstall Raaga.exe";
                foreach (string entry in Directory.GetFileSystemEntries(installDir))
                {
                    if (string.Equals(System.IO.Path.GetFileName(entry), selfName, StringComparison.OrdinalIgnoreCase))
                        continue;
                    if (Directory.Exists(entry)) TryDeleteDirectory(entry);
                    else TryDeleteFile(entry);
                }

                // Deferred cleanup of uninstaller itself once it exits
                try
                {
                    string cmdArgs = string.Format("/c ping -n 2 127.0.0.1 >nul & rmdir /s /q \"{0}\"", installDir);
                    var psi = new ProcessStartInfo("cmd.exe", cmdArgs);
                    psi.CreateNoWindow = true;
                    psi.UseShellExecute = false;
                    psi.WindowStyle = ProcessWindowStyle.Hidden;
                    Process.Start(psi);
                }
                catch { }
            }

            if (onProgress != null) onProgress(1.0, "Raaga has been uninstalled.");
        }

        private static void TryDeleteFile(string path)
        {
            try { if (File.Exists(path)) File.Delete(path); } catch { }
        }

        private static void TryDeleteDirectory(string path)
        {
            try { if (Directory.Exists(path)) Directory.Delete(path, true); } catch { }
        }
    }

    internal sealed class SetupWindow : Window
    {
        private readonly bool _uninstallMode;
        private readonly CliOptions _options;
        private TextBox _pathBox;
        private CheckBox _desktopShortcutBox;
        private CheckBox _launchBox;
        private CheckBox _keepDataBox;
        private Button _primaryBtn;
        private Button _secondaryBtn;
        private TextBlock _statusText;
        private TextBlock _subTitleText;
        private Border _progressTrack;
        private Border _progressFill;
        private StackPanel _optionsPanel;
        private double _lastFraction = 0.0;
        private bool _working = false;
        private bool _completed = false;

        public SetupWindow(bool uninstallMode, CliOptions options)
        {
            _uninstallMode = uninstallMode;
            _options = options;

            Title = uninstallMode ? "Uninstall Raaga" : "Raaga Setup";
            Width = 540;
            Height = uninstallMode ? 360 : 410;
            WindowStartupLocation = WindowStartupLocation.CenterScreen;
            ResizeMode = ResizeMode.NoResize;
            WindowStyle = WindowStyle.None;
            AllowsTransparency = true;
            Background = Brushes.Transparent;

            Content = BuildUi();
            MouseLeftButtonDown += delegate(object sender, MouseButtonEventArgs e)
            {
                if (e.ButtonState == MouseButtonState.Pressed) DragMove();
            };
        }

        private UIElement BuildUi()
        {
            Color greenAccent = Color.FromRgb(0x1D, 0xB9, 0x54);
            Color cardBg = Color.FromRgb(0x0B, 0x0C, 0x10);
            Color panelBg = Color.FromRgb(0x14, 0x15, 0x1B);

            var rootMargin = new Grid { Margin = new Thickness(18) };

            var card = new Border
            {
                CornerRadius = new CornerRadius(20),
                Background = new SolidColorBrush(cardBg),
                BorderThickness = new Thickness(1),
                BorderBrush = new LinearGradientBrush(
                    Color.FromArgb(65, 255, 255, 255),
                    Color.FromArgb(18, 255, 255, 255),
                    90
                ),
                Effect = new DropShadowEffect
                {
                    BlurRadius = 26,
                    ShadowDepth = 6,
                    Opacity = 0.65,
                    Color = Colors.Black
                }
            };

            var cardGrid = new Grid();

            // Subtle ambient emerald top aura
            var aura = new Ellipse
            {
                Width = 360,
                Height = 180,
                HorizontalAlignment = HorizontalAlignment.Center,
                VerticalAlignment = VerticalAlignment.Top,
                Margin = new Thickness(0, -85, 0, 0),
                IsHitTestVisible = false,
                Fill = new RadialGradientBrush(
                    Color.FromArgb(46, 0x1D, 0xB9, 0x54),
                    Color.FromArgb(0, 0x1D, 0xB9, 0x54)
                )
            };
            cardGrid.Children.Add(aura);

            var stack = new StackPanel { Margin = new Thickness(28, 22, 28, 24) };

            // Header bar with close button
            var topBar = new Grid { Margin = new Thickness(0, 0, 0, 18) };
            topBar.ColumnDefinitions.Add(new ColumnDefinition { Width = new GridLength(1, GridUnitType.Star) });
            topBar.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });

            var brandRow = new StackPanel { Orientation = Orientation.Horizontal, VerticalAlignment = VerticalAlignment.Center };
            var logoPill = new Border
            {
                Width = 38,
                Height = 38,
                CornerRadius = new CornerRadius(11),
                Background = new LinearGradientBrush(greenAccent, Color.FromRgb(0x13, 0x7A, 0x39), 45),
                Margin = new Thickness(0, 0, 12, 0),
                Child = new TextBlock
                {
                    Text = "R",
                    Foreground = Brushes.Black,
                    FontSize = 20,
                    FontWeight = FontWeights.Bold,
                    HorizontalAlignment = HorizontalAlignment.Center,
                    VerticalAlignment = VerticalAlignment.Center
                }
            };
            brandRow.Children.Add(logoPill);

            var titleCol = new StackPanel { VerticalAlignment = VerticalAlignment.Center };
            string ver = Program.ReadAppVersion();
            titleCol.Children.Add(new TextBlock
            {
                Text = _uninstallMode ? "Uninstall Raaga" : string.Format("Raaga Desktop  v{0}", ver),
                Foreground = Brushes.White,
                FontSize = 18,
                FontWeight = FontWeights.SemiBold,
                FontFamily = new FontFamily("Segoe UI")
            });
            _subTitleText = new TextBlock
            {
                Text = _uninstallMode
                    ? "Remove Raaga Desktop from your computer"
                    : "High-fidelity desktop audio engine with liquid glass UI",
                Foreground = new SolidColorBrush(Color.FromArgb(165, 255, 255, 255)),
                FontSize = 12,
                Margin = new Thickness(0, 2, 0, 0)
            };
            titleCol.Children.Add(_subTitleText);
            brandRow.Children.Add(titleCol);
            topBar.Children.Add(brandRow);

            var closeBtn = MakeChromeButton("✕", delegate { if (!_working) Close(); });
            Grid.SetColumn(closeBtn, 1);
            topBar.Children.Add(closeBtn);
            stack.Children.Add(topBar);

            // Options Panel
            _optionsPanel = new StackPanel();
            if (!_uninstallMode)
            {
                var pathCard = new Border
                {
                    CornerRadius = new CornerRadius(12),
                    Background = new SolidColorBrush(panelBg),
                    BorderBrush = new SolidColorBrush(Color.FromArgb(24, 255, 255, 255)),
                    BorderThickness = new Thickness(1),
                    Padding = new Thickness(14, 10, 14, 12),
                    Margin = new Thickness(0, 0, 0, 14)
                };
                var pathCol = new StackPanel();
                pathCol.Children.Add(new TextBlock
                {
                    Text = "INSTALL LOCATION",
                    Foreground = new SolidColorBrush(Color.FromArgb(120, 255, 255, 255)),
                    FontSize = 10,
                    FontWeight = FontWeights.Bold,
                    Margin = new Thickness(0, 0, 0, 6)
                });
                _pathBox = new TextBox
                {
                    Text = _options.InstallDir,
                    Foreground = Brushes.White,
                    Background = new SolidColorBrush(Color.FromRgb(0x0D, 0x0E, 0x12)),
                    BorderBrush = new SolidColorBrush(Color.FromArgb(30, 255, 255, 255)),
                    BorderThickness = new Thickness(1),
                    Padding = new Thickness(8, 6, 8, 6),
                    FontSize = 12.5,
                    CaretBrush = Brushes.White
                };
                pathCol.Children.Add(_pathBox);
                pathCard.Child = pathCol;
                _optionsPanel.Children.Add(pathCard);

                _desktopShortcutBox = MakeCheckBox("Create a Desktop shortcut", _options.DesktopShortcut);
                _desktopShortcutBox.Margin = new Thickness(2, 0, 0, 8);
                _optionsPanel.Children.Add(_desktopShortcutBox);

                _launchBox = MakeCheckBox("Launch Raaga after installation", true);
                _launchBox.Margin = new Thickness(2, 0, 0, 14);
                _optionsPanel.Children.Add(_launchBox);
            }
            else
            {
                _keepDataBox = MakeCheckBox("Keep my library, offline cache, downloads and preferences", true);
                _keepDataBox.Margin = new Thickness(2, 6, 0, 22);
                _optionsPanel.Children.Add(_keepDataBox);
            }
            stack.Children.Add(_optionsPanel);

            // Progress block
            _statusText = new TextBlock
            {
                Text = _uninstallMode ? "Ready to remove application files." : "Ready to install.",
                Foreground = new SolidColorBrush(Color.FromArgb(190, 255, 255, 255)),
                FontSize = 12.5,
                Margin = new Thickness(2, 0, 0, 8)
            };
            stack.Children.Add(_statusText);

            _progressTrack = new Border
            {
                Height = 7,
                CornerRadius = new CornerRadius(3.5),
                Background = new SolidColorBrush(Color.FromArgb(26, 255, 255, 255)),
                ClipToBounds = true,
                Margin = new Thickness(0, 0, 0, 22)
            };
            _progressFill = new Border
            {
                HorizontalAlignment = HorizontalAlignment.Left,
                Width = 0,
                Height = 7,
                CornerRadius = new CornerRadius(3.5),
                Background = new LinearGradientBrush(greenAccent, Color.FromRgb(0x4E, 0xE6, 0x82), 0)
            };
            _progressTrack.Child = _progressFill;
            stack.Children.Add(_progressTrack);

            // Action Buttons
            var btnRow = new StackPanel
            {
                Orientation = Orientation.Horizontal,
                HorizontalAlignment = HorizontalAlignment.Right
            };
            _secondaryBtn = MakeButton("Cancel", false, delegate { if (!_working) Close(); });
            _secondaryBtn.Margin = new Thickness(0, 0, 10, 0);
            btnRow.Children.Add(_secondaryBtn);

            _primaryBtn = MakeButton(_uninstallMode ? "Uninstall" : "Install", true, OnPrimaryClicked);
            btnRow.Children.Add(_primaryBtn);
            stack.Children.Add(btnRow);

            cardGrid.Children.Add(stack);
            card.Child = cardGrid;
            rootMargin.Children.Add(card);
            return rootMargin;
        }

        private void OnPrimaryClicked(object sender, RoutedEventArgs e)
        {
            if (_completed)
            {
                Close();
                return;
            }
            if (_working) return;
            _working = true;
            _primaryBtn.IsEnabled = false;
            _secondaryBtn.IsEnabled = false;

            string dir = _uninstallMode ? _options.InstallDir : (_pathBox != null ? _pathBox.Text.Trim() : _options.InstallDir);
            bool desktopShortcut = !_uninstallMode && _desktopShortcutBox != null && (_desktopShortcutBox.IsChecked == true);
            bool launchAfter = !_uninstallMode && _launchBox != null && (_launchBox.IsChecked == true);
            bool keepData = _uninstallMode && (_keepDataBox == null || _keepDataBox.IsChecked == true);

            if (!string.IsNullOrEmpty(dir)) _options.InstallDir = dir;

            Task.Run(delegate
            {
                try
                {
                    Action<double, string> reporter = delegate(double frac, string msg)
                    {
                        Dispatcher.BeginInvoke(new Action(delegate
                        {
                            if (!string.IsNullOrEmpty(msg)) _statusText.Text = msg;
                            if (frac >= 0.0)
                            {
                                _lastFraction = Math.Max(_lastFraction, Math.Min(1.0, frac));
                                double w = _progressTrack.ActualWidth;
                                if (w <= 0) w = 448.0;
                                _progressFill.Width = w * _lastFraction;
                            }
                        }));
                    };

#if UNINSTALLER
                    UninstallerEngine.Run(dir, keepData, reporter);
#else
                    InstallerEngine.Run(dir, desktopShortcut, launchAfter, false, reporter);
#endif
                    Dispatcher.BeginInvoke(new Action(delegate
                    {
                        _working = false;
                        _completed = true;
                        _progressFill.Width = Math.Max(_progressTrack.ActualWidth, 448.0);
                        _primaryBtn.Content = "Finish";
                        _primaryBtn.IsEnabled = true;
                        _secondaryBtn.Visibility = Visibility.Collapsed;
                        if (!_uninstallMode && launchAfter) Close();
                    }));
                }
                catch (Exception ex)
                {
                    Dispatcher.BeginInvoke(new Action(delegate
                    {
                        _working = false;
                        _primaryBtn.IsEnabled = true;
                        _secondaryBtn.IsEnabled = true;
                        _statusText.Foreground = new SolidColorBrush(Color.FromRgb(0xFF, 0x6B, 0x6B));
                        _statusText.Text = "Failed: " + ex.Message;
                    }));
                }
            });
        }

        private static CheckBox MakeCheckBox(string text, bool checkedByDefault)
        {
            return new CheckBox
            {
                Content = new TextBlock
                {
                    Text = text,
                    Foreground = new SolidColorBrush(Color.FromArgb(225, 255, 255, 255)),
                    FontSize = 13
                },
                IsChecked = checkedByDefault,
                Foreground = Brushes.White
            };
        }

        private static Button MakeChromeButton(string label, RoutedEventHandler onClick)
        {
            var btn = new Button
            {
                Content = label,
                Width = 30,
                Height = 30,
                Background = new SolidColorBrush(Color.FromArgb(18, 255, 255, 255)),
                Foreground = new SolidColorBrush(Color.FromArgb(200, 255, 255, 255)),
                BorderThickness = new Thickness(0),
                FontSize = 13,
                Cursor = Cursors.Hand
            };
            btn.Click += onClick;
            return btn;
        }

        private static Button MakeButton(string label, bool primary, RoutedEventHandler onClick)
        {
            Color greenAccent = Color.FromRgb(0x1D, 0xB9, 0x54);
            var btn = new Button
            {
                Content = label,
                MinWidth = 96,
                Height = 36,
                Padding = new Thickness(18, 0, 18, 0),
                Background = primary
                    ? new SolidColorBrush(greenAccent)
                    : new SolidColorBrush(Color.FromArgb(22, 255, 255, 255)),
                Foreground = primary ? Brushes.Black : Brushes.White,
                FontWeight = primary ? FontWeights.Bold : FontWeights.Medium,
                FontSize = 13,
                BorderThickness = new Thickness(0),
                Cursor = Cursors.Hand
            };
            btn.Click += onClick;
            return btn;
        }
    }
}
