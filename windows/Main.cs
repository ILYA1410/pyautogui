using System;
using System.Collections.Generic;
using System.Drawing;
using System.IO;
using System.Runtime.InteropServices;
using System.Threading;
using System.Threading.Tasks;
using System.Windows.Forms;
using System.Xml.Serialization;

[assembly: System.Reflection.AssemblyTitle("PyAutoGUI Clicker")]
[assembly: System.Reflection.AssemblyProduct("PyAutoGUI Clicker")]
[assembly: System.Reflection.AssemblyVersion("1.0.0.0")]
[assembly: System.Reflection.AssemblyFileVersion("1.0.0.0")]

namespace PyAutoGui
{
    internal static class Program
    {
        [STAThread]
        private static void Main()
        {
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            Application.Run(new Dashboard());
        }
    }

    public sealed class Preferences
    {
        public int Button, Target, X, Y, Interval = 120, Burst = 1, Gap = 30, Cycles, Delay = 1500;
        public int StartKey = 5, StopKey = 6, PickKey = 7, Modifiers;
        public bool AlwaysOnTop;
    }

    internal sealed class Dashboard : Form
    {
        private static readonly Color Background = Color.FromArgb(15, 22, 33);
        private static readonly Color Surface = Color.FromArgb(29, 41, 59);
        private static readonly Color Ink = Color.FromArgb(236, 243, 252);
        private static readonly Color Subtle = Color.FromArgb(173, 190, 211);
        private static readonly Color Accent = Color.FromArgb(121, 226, 202);
        private static readonly string SettingsPath = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "PyAutoGUI", "settings.xml");
        private const int ToggleId = 1, StopId = 2, CaptureId = 3;

        private readonly ComboBox mouse = Choice("Left", "Right", "Middle");
        private readonly ComboBox target = Choice("Follow cursor", "Fixed position");
        private readonly ComboBox startKey = KeyChoices(), stopKey = KeyChoices(), pickKey = KeyChoices();
        private readonly ComboBox modifiers = Choice("None", "Ctrl", "Alt", "Ctrl + Alt", "Shift", "Ctrl + Shift");
        private readonly NumericUpDown x = Number(-100000, 100000), y = Number(-100000, 100000);
        private readonly NumericUpDown interval = Number(10, 3600000), burst = Number(1, 100);
        private readonly NumericUpDown gap = Number(1, 60000), cycles = Number(0, 1000000), delay = Number(0, 60000);
        private readonly CheckBox top = new CheckBox { Text = "Always on top", AutoSize = true, Margin = new Padding(0, 9, 0, 4) };
        private readonly Button toggle = ActionButton("Start", true), stop = ActionButton("Stop", false);
        private readonly Button pick = ActionButton("Capture in 3 seconds", false);
        private readonly Label status = LabelFor("Ready", true), count = LabelFor("0 clicks", false);
        private readonly Label shortcuts = LabelFor("", false);
        private readonly System.Windows.Forms.Timer refresh = new System.Windows.Forms.Timer { Interval = 100 };
        private readonly System.Windows.Forms.Timer capture = new System.Windows.Forms.Timer { Interval = 3000 };
        private TableLayoutPanel settings;
        private CancellationTokenSource run;
        private long clicks;

        public Dashboard()
        {
            Text = "PyAutoGUI Clicker";
            MinimumSize = new Size(620, 590);
            ClientSize = new Size(680, 660);
            StartPosition = FormStartPosition.CenterScreen;
            BackColor = Background;
            ForeColor = Ink;
            Font = new Font("Segoe UI", 10);
            AutoScaleMode = AutoScaleMode.Dpi;
            BuildLayout();
            Apply(LoadPreferences());
            target.SelectedIndexChanged += delegate { UpdateTarget(); };
            top.CheckedChanged += delegate { TopMost = top.Checked; };
            foreach (ComboBox item in new[] { startKey, stopKey, pickKey, modifiers })
                item.SelectedIndexChanged += delegate { RegisterShortcuts(); };

            toggle.Click += delegate { Toggle(); };
            stop.Click += delegate { Stop(); };
            pick.Click += delegate
            {
                capture.Stop();
                capture.Start();
                status.Text = "Move the pointer to the target.";
            };
            capture.Tick += delegate { capture.Stop(); CapturePosition(); };
            refresh.Tick += delegate
            {
                UpdateCount();
                if (status.Text == "Starting after the configured delay…" && Interlocked.Read(ref clicks) > 0)
                    status.Text = "Running";
            };
            stop.Enabled = false;
            Shown += delegate { RegisterShortcuts(); };
            FormClosing += delegate { Stop(); capture.Stop(); SavePreferences(); };
        }

        private void BuildLayout()
        {
            var footer = new TableLayoutPanel { Dock = DockStyle.Bottom, Height = 100, RowCount = 3, Padding = new Padding(24, 5, 24, 7) };
            footer.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 70));
            footer.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 30));
            footer.RowStyles.Add(new RowStyle(SizeType.Absolute, 26));
            footer.RowStyles.Add(new RowStyle(SizeType.Absolute, 43));
            footer.RowStyles.Add(new RowStyle(SizeType.Percent, 100));
            footer.Controls.Add(status, 0, 0);
            count.Anchor = AnchorStyles.Right;
            footer.Controls.Add(count, 1, 0);
            var actions = new FlowLayoutPanel { Dock = DockStyle.Fill, Margin = Padding.Empty };
            actions.Controls.Add(toggle);
            actions.Controls.Add(stop);
            footer.Controls.Add(actions, 0, 1);
            footer.SetColumnSpan(actions, 2);
            footer.Controls.Add(shortcuts, 0, 2);
            footer.SetColumnSpan(shortcuts, 2);

            var heading = new Panel { Dock = DockStyle.Top, Height = 89, Padding = new Padding(24, 14, 24, 9) };
            var title = LabelFor("PyAutoGUI Clicker", true);
            title.Font = new Font("Segoe UI Semibold", 22);
            title.Dock = DockStyle.Top;
            var subtitle = LabelFor("Mouse automation for Windows", false);
            subtitle.Dock = DockStyle.Bottom;
            heading.Controls.Add(title);
            heading.Controls.Add(subtitle);

            var scroll = new Panel { Dock = DockStyle.Fill, AutoScroll = true, Padding = new Padding(24, 0, 24, 0) };
            settings = new TableLayoutPanel { Dock = DockStyle.Top, AutoSize = true, ColumnCount = 2, BackColor = Surface, Padding = new Padding(17, 6, 17, 12) };
            settings.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 55));
            settings.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 45));
            Section("Target");
            Field("Mouse button", mouse);
            Field("Position", target);
            Field("Screen coordinates (X, Y)", Pair(x, y));
            Field("Pick a fixed point", pick);
            Section("Timing");
            Field("Interval between burst starts (ms)", interval);
            Field("Clicks per burst", burst);
            Field("Gap within a burst (ms)", gap);
            Field("Burst limit (0 = continuous)", cycles);
            Field("Start delay (ms)", delay);
            Section("Global shortcuts");
            Field("Start / stop", startKey);
            Field("Emergency stop", stopKey);
            Field("Capture current position", pickKey);
            Field("Shared modifier", modifiers);
            settings.Controls.Add(top, 0, settings.RowCount++);
            scroll.Controls.Add(settings);
            Controls.Add(scroll);
            Controls.Add(footer);
            Controls.Add(heading);
        }

        private void Section(string name)
        {
            var label = LabelFor(name, true);
            label.ForeColor = Accent;
            label.Margin = new Padding(0, 12, 0, 5);
            settings.Controls.Add(label, 0, settings.RowCount++);
            settings.SetColumnSpan(label, 2);
        }

        private void Field(string name, Control value)
        {
            int row = settings.RowCount++;
            var label = LabelFor(name, false);
            label.Anchor = AnchorStyles.Left;
            label.Margin = new Padding(0, 4, 8, 4);
            value.Dock = DockStyle.Fill;
            value.Margin = new Padding(0, 3, 0, 3);
            settings.Controls.Add(label, 0, row);
            settings.Controls.Add(value, 1, row);
        }

        private static Control Pair(Control first, Control second)
        {
            var pair = new TableLayoutPanel { AutoSize = true, ColumnCount = 2 };
            pair.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
            pair.ColumnStyles.Add(new ColumnStyle(SizeType.Percent, 50));
            first.Dock = second.Dock = DockStyle.Fill;
            first.Margin = new Padding(0, 0, 5, 0);
            second.Margin = Padding.Empty;
            pair.Controls.Add(first, 0, 0);
            pair.Controls.Add(second, 1, 0);
            return pair;
        }

        private static Label LabelFor(string text, bool prominent)
        {
            return new Label { Text = text, AutoSize = true, ForeColor = prominent ? Ink : Subtle };
        }

        private static Button ActionButton(string text, bool primary)
        {
            var button = new Button { Text = text, Height = 34, Width = 105, AutoSize = true, FlatStyle = FlatStyle.Flat,
                BackColor = primary ? Accent : Color.FromArgb(44, 63, 85), ForeColor = primary ? Background : Ink };
            button.FlatAppearance.BorderSize = 0;
            return button;
        }

        private static ComboBox Choice(params string[] items)
        {
            var list = new ComboBox { DropDownStyle = ComboBoxStyle.DropDownList, BackColor = Background, ForeColor = Ink, FlatStyle = FlatStyle.Flat };
            list.Items.AddRange(items);
            list.SelectedIndex = 0;
            return list;
        }

        private static ComboBox KeyChoices()
        {
            var keys = new string[12];
            for (int i = 0; i < keys.Length; i++) keys[i] = "F" + (i + 1);
            return Choice(keys);
        }

        private static NumericUpDown Number(int min, int max)
        {
            return new NumericUpDown { Minimum = min, Maximum = max, BackColor = Background, ForeColor = Ink, ThousandsSeparator = true };
        }

        private void UpdateTarget() { x.Enabled = y.Enabled = target.SelectedIndex == 1; }
        private void UpdateCount() { count.Text = Interlocked.Read(ref clicks).ToString("N0") + " clicks"; }
        private void Toggle() { if (run == null) Start(); else Stop(); }

        private async void Start()
        {
            Point? point = target.SelectedIndex == 1 ? new Point((int)x.Value, (int)y.Value) : (Point?)null;
            if (point.HasValue && !SystemInformation.VirtualScreen.Contains(point.Value))
            {
                status.Text = "Choose a point on the current desktop.";
                return;
            }

            capture.Stop();
            SavePreferences();
            var plan = new ClickPlan { Button = (MouseButton)mouse.SelectedIndex, Location = point,
                Interval = (int)interval.Value, Burst = (int)burst.Value, Gap = (int)gap.Value,
                Cycles = (int)cycles.Value, Delay = (int)delay.Value };
            var current = new CancellationTokenSource();
            run = current;
            Interlocked.Exchange(ref clicks, 0);
            UpdateCount();
            refresh.Start();
            settings.Enabled = false;
            stop.Enabled = true;
            toggle.Text = "Stop";
            status.Text = plan.Delay > 0 ? "Starting after the configured delay…" : "Running";
            try
            {
                await Task.Run(() => ClickEngine.Run(plan, () => Interlocked.Increment(ref clicks), current.Token));
                status.Text = current.IsCancellationRequested ? "Stopped" : "Completed";
            }
            catch (OperationCanceledException) { status.Text = "Stopped"; }
            catch (Exception error) { status.Text = error.Message; }
            finally
            {
                run = null;
                current.Dispose();
                refresh.Stop();
                UpdateCount();
                stop.Enabled = false;
                toggle.Text = "Start";
                settings.Enabled = true;
            }
        }

        private void Stop()
        {
            if (run == null) return;
            run.Cancel();
            status.Text = "Stopping…";
        }

        private void CapturePosition()
        {
            if (run != null) return;
            capture.Stop();
            Point point = Cursor.Position;
            target.SelectedIndex = 1;
            SetValue(x, point.X);
            SetValue(y, point.Y);
            status.Text = "Captured " + point.X + ", " + point.Y;
        }

        private void RegisterShortcuts()
        {
            if (!IsHandleCreated) return;
            foreach (int id in new[] { ToggleId, StopId, CaptureId }) UnregisterHotKey(Handle, id);
            var failed = new List<string>();
            var registered = new List<string>();
            var assigned = new HashSet<int>();
            var mask = new uint[] { 0, 2, 1, 3, 4, 6 }[modifiers.SelectedIndex] | 0x4000u;
            RegisterShortcut(StopId, stopKey, "stop", mask, assigned, registered, failed);
            RegisterShortcut(ToggleId, startKey, "toggle", mask, assigned, registered, failed);
            RegisterShortcut(CaptureId, pickKey, "pick", mask, assigned, registered, failed);
            shortcuts.Text = failed.Count > 0
                ? "Unavailable: " + string.Join(", ", failed) + ". Choose a different shortcut."
                : string.Join("    ·    ", registered);
        }

        private void RegisterShortcut(int id, ComboBox key, string action, uint mask,
            HashSet<int> assigned, List<string> registered, List<string> failed)
        {
            string name = (modifiers.SelectedIndex == 0 ? "" : modifiers.Text + " + ") + key.Text + " " + action;
            bool available = assigned.Add(key.SelectedIndex)
                && RegisterHotKey(Handle, id, mask, (uint)(Keys.F1 + key.SelectedIndex));
            (available ? registered : failed).Add(name);
        }

        protected override void WndProc(ref Message message)
        {
            if (message.Msg == 0x0312)
            {
                switch (message.WParam.ToInt32())
                {
                    case ToggleId: Toggle(); break;
                    case StopId: Stop(); break;
                    case CaptureId: CapturePosition(); break;
                }
            }
            base.WndProc(ref message);
        }

        private static Preferences LoadPreferences()
        {
            try
            {
                using (var stream = File.OpenRead(SettingsPath))
                    return (Preferences)new XmlSerializer(typeof(Preferences)).Deserialize(stream);
            }
            catch (IOException) { return new Preferences(); }
            catch (UnauthorizedAccessException) { return new Preferences(); }
            catch (InvalidOperationException) { return new Preferences(); }
        }

        private void Apply(Preferences p)
        {
            Select(mouse, p.Button); Select(target, p.Target);
            SetValue(x, p.X); SetValue(y, p.Y); SetValue(interval, p.Interval);
            SetValue(burst, p.Burst); SetValue(gap, p.Gap); SetValue(cycles, p.Cycles); SetValue(delay, p.Delay);
            Select(startKey, p.StartKey); Select(stopKey, p.StopKey); Select(pickKey, p.PickKey);
            Select(modifiers, p.Modifiers);
            TopMost = top.Checked = p.AlwaysOnTop;
            UpdateTarget();
        }

        private static void Select(ComboBox combo, int index)
        {
            combo.SelectedIndex = Math.Max(0, Math.Min(combo.Items.Count - 1, index));
        }

        private static void SetValue(NumericUpDown numeric, int value)
        {
            numeric.Value = Math.Max(numeric.Minimum, Math.Min(numeric.Maximum, value));
        }

        private void SavePreferences()
        {
            var p = new Preferences { Button = mouse.SelectedIndex, Target = target.SelectedIndex, X = (int)x.Value,
                Y = (int)y.Value, Interval = (int)interval.Value, Burst = (int)burst.Value, Gap = (int)gap.Value,
                Cycles = (int)cycles.Value, Delay = (int)delay.Value, StartKey = startKey.SelectedIndex,
                StopKey = stopKey.SelectedIndex, PickKey = pickKey.SelectedIndex, Modifiers = modifiers.SelectedIndex,
                AlwaysOnTop = top.Checked };
            string pending = SettingsPath + "." + Guid.NewGuid().ToString("N") + ".tmp";
            try
            {
                Directory.CreateDirectory(Path.GetDirectoryName(SettingsPath));
                using (var stream = File.Create(pending))
                    new XmlSerializer(typeof(Preferences)).Serialize(stream, p);
                if (File.Exists(SettingsPath)) File.Replace(pending, SettingsPath, null);
                else File.Move(pending, SettingsPath);
            }
            catch (IOException) { }
            catch (UnauthorizedAccessException) { }
            finally
            {
                try { File.Delete(pending); }
                catch (IOException) { }
                catch (UnauthorizedAccessException) { }
            }
        }

        [DllImport("user32.dll")]
        private static extern bool RegisterHotKey(IntPtr window, int id, uint modifiers, uint key);

        [DllImport("user32.dll")]
        private static extern bool UnregisterHotKey(IntPtr window, int id);
    }
}
