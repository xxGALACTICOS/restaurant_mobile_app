from __future__ import annotations

from typing import Any, Callable

from agent.tools.common import (
    NOTIFICATIONS_TABLE,
    ToolContext,
    clamp_limit,
)


def create_notification_tools(ctx: ToolContext) -> list[Callable[..., dict[str, Any]]]:
    """Account notification tools strictly scoped to `recipient_id = ctx.user.user_id`."""

    def get_my_notifications(
        unread_only: bool = False,
        kind: str = "",
        limit: int = 20,
    ) -> dict[str, Any]:
        """Get account notifications for the currently logged-in user.

        Args:
            unread_only: If True, return only unread notifications.
            kind: Optional notification kind filter (e.g. "queue", "confirmed", "cancelled").
            limit: Maximum number of notifications to return (1-100).

        Returns:
            Dictionary with `ok`, `unread_count`, `count`, and `notifications`.
        """
        ctx.notify(
            "get_my_notifications",
            {"unread_only": unread_only, "kind": kind, "limit": limit},
        )
        try:
            db = ctx.get_db()
            resp = (
                db.table(NOTIFICATIONS_TABLE)
                .select("*")
                .eq("recipient_id", ctx.user.user_id)
                .execute()
            )
            all_rows = sorted(
                resp.data or [],
                key=lambda r: str(r.get("created_at") or ""),
                reverse=True,
            )
            unread_count = sum(1 for r in all_rows if not bool(r.get("is_read", False)))

            kind_q = kind.strip().lower()
            filtered: list[dict[str, Any]] = []
            for row in all_rows:
                if unread_only and bool(row.get("is_read", False)):
                    continue
                if kind_q and str(row.get("kind") or "").lower() != kind_q:
                    continue
                filtered.append(row)

            limited = filtered[: clamp_limit(limit)]
            return {
                "ok": True,
                "unread_count": unread_count,
                "count": len(limited),
                "notifications": limited,
            }
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    def mark_notifications_read(notification_id: str = "") -> dict[str, Any]:
        """Mark one specific notification or all unread notifications as read.

        Args:
            notification_id: Optional notification UUID. Leave empty to mark all unread
                notifications for the current user as read.

        Returns:
            Dictionary with `ok` and `updated_count` (or `error`).
        """
        nid = notification_id.strip()
        ctx.notify("mark_notifications_read", {"notification_id": nid})
        try:
            db = ctx.get_db()
            if nid:
                check = (
                    db.table(NOTIFICATIONS_TABLE)
                    .select("id, recipient_id, is_read")
                    .eq("id", nid)
                    .eq("recipient_id", ctx.user.user_id)
                    .limit(1)
                    .execute()
                )
                if not check.data:
                    return {
                        "ok": False,
                        "error": f"Notification '{nid}' not found for current user.",
                    }
                db.table(NOTIFICATIONS_TABLE).update({"is_read": True}).eq(
                    "id", nid
                ).eq("recipient_id", ctx.user.user_id).execute()
                return {"ok": True, "updated_count": 1, "notification_id": nid}

            unread_resp = (
                db.table(NOTIFICATIONS_TABLE)
                .select("id")
                .eq("recipient_id", ctx.user.user_id)
                .eq("is_read", False)
                .execute()
            )
            unread_ids = [r["id"] for r in (unread_resp.data or []) if r.get("id")]
            if unread_ids:
                db.table(NOTIFICATIONS_TABLE).update({"is_read": True}).eq(
                    "recipient_id", ctx.user.user_id
                ).eq("is_read", False).execute()
            return {"ok": True, "updated_count": len(unread_ids)}
        except Exception as exc:
            return {"ok": False, "error": str(exc)}

    return [get_my_notifications, mark_notifications_read]
