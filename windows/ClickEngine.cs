using System;
using System.ComponentModel;
using System.Diagnostics;
using System.Drawing;
using System.Runtime.InteropServices;
using System.Threading;
using System.Threading.Tasks;

namespace PyAutoGui
{
    internal enum MouseButton { Left, Right, Middle }

    internal sealed class ClickPlan
    {
        public MouseButton Button;
        public Point? Location;
        public int Interval, Burst, Gap, Cycles, Delay;
    }

    internal static class ClickEngine
    {
        public static async Task Run(ClickPlan plan, Action clicked, CancellationToken token)
        {
            await Task.Delay(plan.Delay, token).ConfigureAwait(false);
            var clock = Stopwatch.StartNew();
            for (long cycle = 0; plan.Cycles == 0 || cycle < plan.Cycles; cycle++)
            {
                var cycleStart = clock.ElapsedMilliseconds;
                for (int index = 0; index < plan.Burst; index++)
                {
                    token.ThrowIfCancellationRequested();
                    NativeClick(plan.Button, plan.Location);
                    clicked();
                    if (index + 1 < plan.Burst)
                        await Task.Delay(plan.Gap, token).ConfigureAwait(false);
                }
                if (plan.Cycles == 0 || cycle + 1 < plan.Cycles)
                {
                    long remainder = plan.Interval - (clock.ElapsedMilliseconds - cycleStart);
                    if (remainder > 0)
                        await Task.Delay((int)remainder, token).ConfigureAwait(false);
                }
            }
        }

        private static void NativeClick(MouseButton button, Point? location)
        {
            uint down = button == MouseButton.Left ? 2u : button == MouseButton.Right ? 8u : 32u;
            var inputs = new Input[location.HasValue ? 3 : 2];
            if (location.HasValue)
            {
                var desktop = System.Windows.Forms.SystemInformation.VirtualScreen;
                Point p = location.Value;
                if (!desktop.Contains(p))
                    throw new InvalidOperationException("The target is outside the current desktop.");
                int x = (int)(((long)(p.X - desktop.Left) * 65536 + 32768) / desktop.Width);
                int y = (int)(((long)(p.Y - desktop.Top) * 65536 + 32768) / desktop.Height);
                inputs[0].Mouse = new MouseInput { X = x, Y = y, Flags = 0xC001 };
            }
            inputs[inputs.Length - 2].Mouse.Flags = down;
            inputs[inputs.Length - 1].Mouse.Flags = down << 1;
            int size = Marshal.SizeOf(typeof(Input));
            uint sent = SendInput((uint)inputs.Length, inputs, size);
            if (sent == inputs.Length) return;

            int error = Marshal.GetLastWin32Error();
            if (sent == inputs.Length - 1)
                SendInput(1, new[] { inputs[inputs.Length - 1] }, size);
            string detail = error == 0 ? "" : " " + new Win32Exception(error).Message;
            throw new InvalidOperationException("Windows rejected mouse input. Check the target window's privileges." + detail);
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct Input
        {
            private uint type; // INPUT_MOUSE is zero.
            public MouseInput Mouse;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct MouseInput
        {
            public int X, Y;
            public uint Data, Flags, Time;
            public UIntPtr Extra;
        }

        [DllImport("user32.dll", SetLastError = true)]
        private static extern uint SendInput(uint count, Input[] inputs, int size);
    }
}
