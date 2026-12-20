from flask import Blueprint, jsonify, request

from . import config, core, diag

bp = Blueprint("standar", __name__, url_prefix="/standar")


def init():
    """Dipanggil sekali saat aplikasi mulai: cek info/update di latar belakang (maks. sekali per 6 jam)."""
    core.refresh_async(force=False)


@bp.get("/state")
def get_state():
    s = core.state()
    s["config"] = {
        "app_name": config.APP_NAME, "attribution": config.ATTRIBUTION, "byline": config.BYLINE,
        "repo_url": config.REPO_URL, "license_url": config.LICENSE_URL, "notice_url": config.NOTICE_URL,
        "usage_note": config.USAGE_NOTE,
    }
    return jsonify(s)


@bp.post("/refresh")
def refresh():
    core.refresh(force=True)
    return get_state()


@bp.post("/read")
def read_all():
    core.mark_all_read()
    return jsonify({"ok": True})


@bp.get("/report")
def report():
    return jsonify({"text": diag.report(), "issue_url": diag.issue_url()})


@bp.post("/report/clear")
def report_clear():
    diag.clear()
    return jsonify({"text": diag.report(), "issue_url": diag.issue_url()})


@bp.post("/nudge/<choice>")
def nudge(choice):
    core.nudge(choice)
    return jsonify({"ok": True})


@bp.post("/important/<ann_id>")
def important(ann_id):
    core.important_seen(ann_id)
    return jsonify({"ok": True})
