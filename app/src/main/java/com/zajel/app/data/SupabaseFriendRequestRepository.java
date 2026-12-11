    /**
     * Cancels a pending request sent by the current user.
     */
    public void cancelOutgoingRequest(
            String targetUserId,
            Callback<Void> callback
    ) {
        executor.execute(() -> {
            try {
                UserSession user = required();
                String targetId = validateTarget(targetUserId, user);

                String path =
                        "/rest/v1/friend_requests"
                        + "?sender_id=eq." + encode(user.userId)
                        + "&receiver_id=eq." + encode(targetId)
                        + "&status=eq.pending";

                api.request(
                        "DELETE",
                        path,
                        user.accessToken,
                        null
                );

                callback.success(null);

            } catch (Exception error) {
                callback.error(error);
            }
        });
    }
