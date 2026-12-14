#include "DialogPaste.hpp"
#include <cassert>
#include <string>

struct Field {
    std::string value = "existing";
    int writes = 0;
    bool locked = false;
    bool readonly() const { return locked; }
    bool set_str(const std::string& s) {
        value = s;
        ++writes;
        return true;
    }
};

int main()
{
    // Use SDL's private dummy clipboard, never the user's pasteboard.
    if (!SDL_SetHintWithPriority(SDL_HINT_VIDEO_DRIVER, "dummy", SDL_HINT_OVERRIDE)
        || !SDL_Init(SDL_INIT_VIDEO))
        return 1;
    assert(std::string(SDL_GetCurrentVideoDriver()) == "dummy");
    const char* sample = " テスト !&% ";
    assert(SDL_SetClipboardText(sample));
    Field field;
    SDL_KeyboardEvent key{};
    key.type = SDL_EVENT_KEY_DOWN;
    key.key = SDLK_V;
    assert(pasteIntoDialog(key, &field) && field.writes == 0);
    key.mod = SDL_KMOD_LGUI;
    assert(pasteIntoDialog(key, &field) && field.value == sample && field.writes == 1);
    key.repeat = true;
    assert(pasteIntoDialog(key, &field) && field.writes == 1);
    key.repeat = false;
    key.type = SDL_EVENT_KEY_UP;
    assert(pasteIntoDialog(key, &field) && field.writes == 1);
    key.type = SDL_EVENT_KEY_DOWN;
    key.mod = SDL_KMOD_RCTRL;
    assert(pasteIntoDialog(key, &field) && field.writes == 2);
    field.locked = true;
    assert(pasteIntoDialog(key, &field) && field.writes == 2);
    field.locked = false;
    assert(SDL_SetClipboardText(""));
    assert(pasteIntoDialog(key, &field) && field.writes == 2);
    SDL_Quit();
}
