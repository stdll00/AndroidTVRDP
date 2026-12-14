#pragma once

#include <SDL3/SDL.h>
#include <memory>

// Only handle local credential fields. Do not change keys sent to the session.
template <typename Field>
bool pasteIntoDialog(const SDL_KeyboardEvent& key, Field* field)
{
    if (key.type != SDL_EVENT_KEY_DOWN || key.repeat || key.key != SDLK_V ||
        !(key.mod & (SDL_KMOD_GUI | SDL_KMOD_CTRL)) || (key.mod & SDL_KMOD_ALT) ||
        !field || field->readonly())
        return true;

    std::unique_ptr<char, decltype(&SDL_free)> text(SDL_GetClipboardText(), SDL_free);
    if (!text || !*text)
        return true;

    // Preserve the existing Ctrl+V behavior: replace the entire field.
    return field->set_str(text.get());
}
