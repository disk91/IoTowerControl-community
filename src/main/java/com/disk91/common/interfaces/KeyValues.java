package com.disk91.common.interfaces;

import com.disk91.common.tools.CloneableObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

import java.util.ArrayList;

@Tag(name = "Key with multiple values attached", description = "Structure with one key and multiple values attached")
public class KeyValues implements CloneableObject<KeyValues> {

    // Group Name
    @Schema(
            description = "Name of the key",
            example = "networkId",
            requiredMode = Schema.RequiredMode.REQUIRED
    )
    protected String key;

    // Associated Role
    @Schema(
            description = "Associated values",
            example = "[1234, abcd]",
            requiredMode = Schema.RequiredMode.REQUIRED
    ) protected ArrayList<String> values;

    // === HELPER ===

    public void setOnKeyValue(String key, String value) {
        this.key = key;
        this.values = new ArrayList<>();
        this.values.add(value);
    }

    public boolean searchValue(String value) {
        if ( this.values == null ) return false;
        for ( String v : this.values ) {
            if ( v.equals(value) ) return true;
        }
        return false;
    }

    public void addOneValue(String value) {
        if ( this.values == null ) this.values = new ArrayList<>();
        this.values.add(value);
    }

    // === CLONE ===

    public KeyValues clone() {
        KeyValues u = new KeyValues();
        u.setKey(key);
        u.setValues(new ArrayList<>(values));
        return u;
    }

    // === GETTER / SETTER ===


    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
    }

    public ArrayList<String> getValues() {
        return values;
    }

    public void setValues(ArrayList<String> values) {
        this.values = values;
    }
}
