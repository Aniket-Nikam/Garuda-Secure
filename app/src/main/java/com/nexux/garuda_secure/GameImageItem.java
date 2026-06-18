package com.nexux.garuda_secure;

public class GameImageItem {

    public enum Type { AI, REAL }

    private final String imageUrl;
    private final Type   type;
    private final String hint;       // educational hint shown after reveal
    private boolean selected = false;

    public GameImageItem(String imageUrl, Type type, String hint) {
        this.imageUrl = imageUrl;
        this.type     = type;
        this.hint     = hint;
    }

    public String  getImageUrl()          { return imageUrl; }
    public Type    getType()              { return type; }
    public String  getHint()             { return hint; }
    public boolean isSelected()           { return selected; }
    public void    setSelected(boolean s) { this.selected = s; }
    public boolean isAI()                 { return type == Type.AI; }
}