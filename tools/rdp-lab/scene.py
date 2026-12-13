"""A stationary RDP desktop that changes color on direction or action keys."""
import os
import tkinter as tk

COLORS = ("#e02020", "#20e020", "#2020e0")
BRIGHT_COLORS = ("#f03030", "#30f030", "#3030f0")
KEYS = {"Up", "Down", "Left", "Right", "Return", "Escape"}

root = tk.Tk()
root.title("RDP input latency scene")
root.overrideredirect(True)
root.geometry(f"{root.winfo_screenwidth()}x{root.winfo_screenheight()}+0+0")
root.configure(bg=COLORS[0])
label = tk.Label(root, text="Press a direction, Enter, or Escape",
                 bg=COLORS[0], fg="white", font=("Sans", 26))
label.pack(pady=30)
presses = 0
held = set()


def press(event):
    global presses
    if event.keysym not in KEYS or event.keysym in held:
        return
    held.add(event.keysym)
    presses += 1
    color = COLORS[presses % len(COLORS)]
    label.configure(text=f"{presses}    {event.keysym}", bg=color)
    root.configure(bg=color)
    print(f"down {event.keysym} {presses}", flush=True)


def release(event):
    if event.keysym in held:
        held.remove(event.keysym)
        print(f"up {event.keysym}", flush=True)


if os.environ.get("RDP_BENCH_MOTION") == "1":
    # Keep supplying frames while leaving the center pixel available for input timing.
    strip = tk.Canvas(root, width=640, height=72, bg="#182234", highlightthickness=0)
    strip.place(x=0, y=600)
    marker = strip.create_rectangle(0, 4, 64, 68, fill="white")

    def animate(frame=0):
        left = abs(frame % 72 - 36) * 16
        strip.coords(marker, left, 4, left + 64, 68)
        root.after(33, animate, frame + 1)

    def refresh_background(bright=False):
        # Keep the same hue for timing while periodically repainting the full desktop.
        # This gives decoders with delayed output another full update after connection.
        color = (BRIGHT_COLORS if bright else COLORS)[presses % len(COLORS)]
        label.configure(bg=color)
        root.configure(bg=color)
        root.after(250, refresh_background, not bright)

    animate()
    refresh_background()


root.bind("<KeyPress>", press)
root.bind("<KeyRelease>", release)
root.update_idletasks()
root.focus_force()
root.mainloop()
