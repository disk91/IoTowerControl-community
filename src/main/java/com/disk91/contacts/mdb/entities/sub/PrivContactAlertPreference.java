package com.disk91.contacts.mdb.entities.sub;

import com.disk91.users.mdb.entities.sub.UserAlertPreference;

public class PrivContactAlertPreference extends UserAlertPreference {

    @Override
    public PrivContactAlertPreference clone() {
        return (PrivContactAlertPreference) super.clone();
    }
}
