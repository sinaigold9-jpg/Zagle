package com.zajel.app.data;

import com.zajel.app.core.ShareLinks;
import com.zajel.app.domain.ShareResolution;

public interface ShareRepository {

    /** يفحص رابط مجموعة أو منشور ويحدد ما يحق للمستخدم فعله. */
    void resolve(
            ShareLinks.Target target,
            Callback<ShareResolution> cb
    );

    /**
     * مجموعة عامة: انضمام مباشر ويعيد معرّف المحادثة.
     * مجموعة خاصة: طلب انضمام ويعيد معرّف الطلب.
     */
    void joinGroup(
            String groupId,
            boolean privateGroup,
            Callback<String> cb
    );

    interface Callback<T> {
        void success(T value);

        void error(Exception error);
    }
}
