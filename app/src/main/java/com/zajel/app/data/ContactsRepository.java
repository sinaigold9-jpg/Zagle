package com.zajel.app.data;

import java.util.List;

public interface ContactsRepository {
    void readDeviceContacts(Callback<List<com.zajel.app.domain.ContactEntry>> callback);
    interface Callback<T> { void success(T value); void error(Exception error); }
}
