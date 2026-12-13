"""A stationary RDP desktop that changes color on direction or action keys."""
import tkinter as tk

COLORS = ("#e02020", "#20e020", "#2020e0")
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


root.bind("<KeyPress>", press)
root.bind("<KeyRelease>", release)
root.update_idletasks()
root.focus_force()
root.mainloop()
