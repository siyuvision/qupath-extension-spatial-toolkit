#!/usr/bin/env python3
"""
Spatial Figures — thin scimap backend for QuPath.

Reads a work directory written by SpatialFigures.groovy:
  cells.csv          image,cell_id,centroid_x_um,centroid_y_um,classification,<markers...>
  thresholds.csv     optional; Phenotype Caller format
  params.txt         key|value lines (no JSON — QuPath Groovy has no groovy-json)

Writes PNGs and cluster_labels.csv into outdir (from params).
"""

from __future__ import annotations

# Must be set before numba/scimap import. Some Windows builds crash with
# "LLVM ERROR: Symbol not found: __svml_sqrtf8" otherwise.
import os

os.environ.setdefault("NUMBA_DISABLE_INTEL_SVML", "1")

import csv
import sys
import traceback

def read_params(path: str) -> dict:
    out = {}
    with open(path, "r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#") or "|" not in line:
                continue
            k, v = line.split("|", 1)
            out[k.strip()] = v.strip()
    return out


def log(msg: str) -> None:
    print(msg, flush=True)


# Language of the human-readable part of the log lines ("lang" in params.txt).
# The PREFIX| tags stay as they are; figure text stays English (it goes into papers).
LANG = "en"

ZH = {
    "Loading cells": "正在加载细胞",
    "loading cells from {}": "正在从 {} 加载细胞",
    "markers missing from cells.csv: {}": "cells.csv 中缺少这些 marker：{}",
    "cells.csv is empty": "cells.csv 是空的",
    "loaded {} thresholds": "已加载 {} 个阈值",
    "rescaled with log1p(intensity)/log1p(threshold)": "已按 log1p(强度)/log1p(阈值) 缩放",
    "anndata not installed: {}": "未安装 anndata：{}",
    "scimap not installed: {}": "未安装 scimap：{}",
    "Leiden clustering (silent for a while on large data)": "Leiden 聚类（数据量大时会有一段时间没有输出）",
    "running leiden clustering": "正在运行 Leiden 聚类",
    "leiden produced no label column": "Leiden 没有生成标签列",
    "leiden failed: {}": "Leiden 聚类失败：{}",
    "Phenotyping from your rules": "正在按你的规则判定表型",
    "missing phenotype_workflow.csv — fill rules in Spatial Figures": "缺少 phenotype_workflow.csv，请在空间作图中填写规则",
    "phenotype mode needs Phenotype Caller thresholds. Data tab → Load thresholds CSV… then re-run. "
    "Or switch Label source to 'classification' to use QuPath Phenotype Caller combo classes directly.":
        "“表型”模式需要表型判定的阈值。请在数据标签页点“加载阈值 CSV…”后重新运行。"
        "或者把标签来源改为“分类”，直接使用表型判定生成的 QuPath 组合分类。",
    "phenotype workflow: {} rules, columns={}": "表型规则：{} 条，列={}",
    "rules use markers without thresholds: {}. Loaded thresholds for: {}":
        "规则中用到了没有阈值的 marker：{}。已加载阈值的 marker：{}",
    "threshold {} = {:g}": "阈值 {} = {:g}",
    "scimap.pp.rescale with manual gates (pos = value > 0.5)": "已用手动门值执行 scimap.pp.rescale（值 > 0.5 为阳性）",
    "scimap.pp.rescale failed ({}); keeping log1p/threshold matrix": "scimap.pp.rescale 失败（{}）；继续使用 log1p/阈值矩阵",
    "after rescale: {} pos (>0.5) = {:.1f}% of cells": "缩放后：{} 阳性（>0.5）占细胞的 {:.1f}%",
    "phenotype_cells done: {} (Other/unmatched={}, {:.1f}%)": "phenotype_cells 完成：{}（Other/未匹配={}，{:.1f}%）",
    "phenotype workflow failed: {}": "表型判定失败：{}",
    "merged {} rare QuPath classes (<{} cells) into Other": "已把 {} 个稀有 QuPath 分类（少于 {} 个细胞）合并为 Other",
    "using classification as {}: {} raw combos → {} plotted classes": "使用分类作为 {}：{} 个原始组合 → {} 个绘图类别",
    "n_cells={} n_labels={}": "细胞数={} 标签数={}",
    "Building figures": "正在生成图表",
    "heatmap": "热图",
    "scimap heatmap failed ({}); writing fallback": "scimap 热图失败（{}）；改用备用方法绘制",
    "fallback heatmap failed: {}": "备用热图也失败了：{}",
    "spatial scatter (equal µm axes, Y down like QuPath)": "空间散点图（µm 等比例坐标轴，Y 轴向下，与 QuPath 一致）",
    "spatial plot failed ({}); trying scimap fallback": "空间散点图失败（{}）；尝试 scimap 备用方法",
    "scimap spatial failed: {}": "scimap 空间图失败：{}",
    "fallback spatial failed: {}": "备用空间图也失败了：{}",
    "UMAP via scimap (no PCA — ~6 markers is already low-D)": "用 scimap 计算 UMAP（不做 PCA：约 6 个 marker 本身就是低维）",
    "scimap UMAP failed ({}); trying scanpy fallback": "scimap UMAP 失败（{}）；尝试 scanpy 备用方法",
    "UMAP skipped: {}": "已跳过 UMAP：{}",
    "spatial interaction radius={}": "空间相互作用，半径={}",
    "interaction skipped: {}": "已跳过相互作用分析：{}",
    "UMAP has {} rows for {} cells; not written": "UMAP 有 {} 行，但细胞有 {} 个；未写入",
    "wrote cluster_summary.csv ({} clusters)": "已写入 cluster_summary.csv（{} 个聚类）",
    "cluster {}: n={}  suggest≈ {}": "聚类 {}：n={}  建议≈ {}",
    "cluster_summary failed: {}": "cluster_summary 失败：{}",
    "Done": "完成",
}


def tr(en: str, *args) -> str:
    """The text for an English template: Chinese when lang is zh, else English."""
    s = ZH.get(en, en) if LANG == "zh" else en
    try:
        return s.format(*args)
    except Exception:
        return en.format(*args)


def main(work_dir: str) -> int:
    params_path = os.path.join(work_dir, "params.txt")
    cells_path = os.path.join(work_dir, "cells.csv")
    thr_path = os.path.join(work_dir, "thresholds.csv")

    if not os.path.isfile(params_path) or not os.path.isfile(cells_path):
        log("ERROR|missing params.txt or cells.csv")
        return 2

    params = read_params(params_path)
    global LANG
    LANG = "zh" if params.get("lang", "en") == "zh" else "en"
    outdir = params.get("outdir") or work_dir
    os.makedirs(outdir, exist_ok=True)

    markers = [m for m in params.get("markers", "").split(",") if m.strip()]
    use_thresholds = params.get("use_thresholds", "1") == "1"
    do_umap = params.get("do_umap", "1") == "1"
    do_interaction = params.get("do_interaction", "1") == "1"
    method = params.get("method", "phenotype")  # phenotype | classification | leiden
    radius_um = float(params.get("radius_um", "30") or "30")
    leiden_res = float(params.get("leiden_resolution", "0.4") or "0.4")
    min_class_count = int(float(params.get("min_class_count", "50") or "50"))
    label_key = params.get("label_key", "phenotype")
    workflow_path = os.path.join(work_dir, "phenotype_workflow.csv")

    log("STAGE|" + tr("Loading cells"))
    log("INFO|" + tr("loading cells from {}", cells_path))
    import pandas as pd
    import numpy as np

    df = pd.read_csv(cells_path)
    if not markers:
        skip = {"image", "cell_id", "centroid_x_um", "centroid_y_um", "classification"}
        markers = [c for c in df.columns if c not in skip]
    missing = [m for m in markers if m not in df.columns]
    if missing:
        log("ERROR|" + tr("markers missing from cells.csv: {}", ",".join(missing)))
        return 3
    if df.empty:
        log("ERROR|" + tr("cells.csv is empty"))
        return 3

    # Thresholds: Phenotype Caller CSV → marker -> threshold
    thr = {}
    if use_thresholds and os.path.isfile(thr_path):
        tdf = pd.read_csv(thr_path)
        if "marker" in tdf.columns and "threshold" in tdf.columns:
            for _, row in tdf.iterrows():
                try:
                    m = str(row["marker"]).strip()
                    t = float(row["threshold"])
                    if m and np.isfinite(t) and t > 0:
                        thr[m] = t
                except Exception:
                    pass
        log("INFO|" + tr("loaded {} thresholds", len(thr)))

    X = df[markers].astype(float).to_numpy()
    X = np.nan_to_num(X, nan=0.0)
    # Match run_scimap_clustering.py: log1p then / log1p(gate) so ~1 means positive.
    if thr:
        X_log = np.log1p(np.clip(X, 0, None))
        scale = np.array([np.log1p(thr.get(m, 1.0)) for m in markers], dtype=float)
        scale[scale <= 0] = 1.0
        X_rescaled = X_log / scale
        log("INFO|" + tr("rescaled with log1p(intensity)/log1p(threshold)"))
    else:
        X_rescaled = X.copy()

    try:
        import anndata as ad
    except Exception as e:
        log("ERROR|" + tr("anndata not installed: {}", e))
        return 4

    obs = pd.DataFrame(
        {
            "imageid": df["image"].astype(str) if "image" in df.columns else "image",
            "cell_id": df["cell_id"].astype(str),
            "X_centroid": df["centroid_x_um"].astype(float),
            "Y_centroid": df["centroid_y_um"].astype(float),
        }
    )
    if "classification" in df.columns:
        obs["classification"] = (
            df["classification"].fillna("Unclassified").astype(str).replace({"": "Unclassified"})
        )
    else:
        obs["classification"] = "Unclassified"

    adata = ad.AnnData(X=X_rescaled, obs=obs, var=pd.DataFrame(index=markers))
    adata.layers["raw"] = X
    adata.obsm["spatial"] = obs[["X_centroid", "Y_centroid"]].to_numpy()
    adata.obs["X_centroid"] = obs["X_centroid"].values
    adata.obs["Y_centroid"] = obs["Y_centroid"].values
    adata.raw = adata.copy()

    try:
        import scimap as sm
    except Exception as e:
        log("ERROR|" + tr("scimap not installed: {}", e))
        return 4

    # ---- phenotype / cluster labels ---------------------------------------
    if method == "leiden":
        log("STAGE|" + tr("Leiden clustering (silent for a while on large data)"))
        log("INFO|" + tr("running leiden clustering"))
        try:
            adata = sm.tl.cluster(
                adata, method="leiden", resolution=leiden_res, use_raw=False, log=False
            )
            src = "leiden" if "leiden" in adata.obs.columns else None
            if src is None:
                for c in adata.obs.columns:
                    if "leiden" in c.lower() or "cluster" in c.lower():
                        src = c
                        break
            if src is None:
                log("ERROR|" + tr("leiden produced no label column"))
                return 5
            adata.obs[label_key] = adata.obs[src].astype(str)
        except Exception as e:
            log("ERROR|" + tr("leiden failed: {}", e))
            traceback.print_exc()
            return 5
    elif method == "phenotype":
        log("STAGE|" + tr("Phenotyping from your rules"))
        # Prior-knowledge workflow (same idea as run_scimap_clustering.py)
        if not os.path.isfile(workflow_path):
            log("ERROR|" + tr("missing phenotype_workflow.csv — fill rules in Spatial Figures"))
            return 6
        # Without Phenotype Caller thresholds, X is raw intensity and
        # phenotype_cells uses gate=0.5 → nearly every cell looks "pos".
        # That floods nested rules like Tumor→PDL1+ Tumor.
        if not thr:
            log(
                "ERROR|"
                + tr(
                    "phenotype mode needs Phenotype Caller thresholds. Data tab → Load thresholds CSV… then re-run. "
                    "Or switch Label source to 'classification' to use QuPath Phenotype Caller combo classes directly."
                )
            )
            return 6
        try:
            wf = pd.read_csv(workflow_path)
            # Drop completely empty marker columns (all blank gates)
            keep = [c for c in wf.columns if c in ("parent", "phenotype") or wf[c].astype(str).str.strip().replace("nan", "").ne("").any()]
            wf = wf[keep]
            log("INFO|" + tr("phenotype workflow: {} rules, columns={}", len(wf), list(wf.columns)))
            used_markers = [c for c in wf.columns if c not in ("parent", "phenotype")]
            missing_gates = [m for m in used_markers if m not in thr]
            if missing_gates:
                log(
                    "ERROR|"
                    + tr(
                        "rules use markers without thresholds: {}. Loaded thresholds for: {}",
                        missing_gates,
                        sorted(thr.keys()),
                    )
                )
                return 6
            for m, t in thr.items():
                if m in markers:
                    log("INFO|" + tr("threshold {} = {:g}", m, t))
            # Prefer scimap rescale when gates exist (values >0.5 => positive)
            try:
                gates = pd.DataFrame(
                    {
                        "markers": list(thr.keys()),
                        "gates": [float(np.log1p(v)) for v in thr.values()],
                    }
                )
                # Rebuild AnnData on raw for scimap.pp.rescale
                adata_raw = ad.AnnData(
                    X=np.log1p(np.clip(X, 0, None)),
                    obs=adata.obs.copy(),
                    var=pd.DataFrame(index=markers),
                )
                adata_raw.obsm["spatial"] = adata.obsm["spatial"]
                adata_raw.obs["X_centroid"] = adata.obs["X_centroid"]
                adata_raw.obs["Y_centroid"] = adata.obs["Y_centroid"]
                adata_raw.raw = adata_raw.copy()
                adata = sm.pp.rescale(adata_raw, gate=gates, log=False, imageid="imageid")
                # A value on the gate lands on 0.5 or, by rounding, just below it. The
                # Phenotype Caller counts it as positive, so put it clearly above.
                Xr = np.array(adata.X, dtype=float)
                Xr[np.abs(Xr - 0.5) < 1e-9] = 0.5 + 1e-6
                adata.X = Xr
                log("INFO|" + tr("scimap.pp.rescale with manual gates (pos = value > 0.5)"))
            except Exception as e:
                log("WARN|" + tr("scimap.pp.rescale failed ({}); keeping log1p/threshold matrix", e))
            # Diagnostics: fraction "positive" before calling phenotype_cells
            Xuse = adata.X
            if hasattr(Xuse, "toarray"):
                Xuse = Xuse.toarray()
            Xuse = np.asarray(Xuse, dtype=float)
            for j, m in enumerate(markers):
                frac = float(np.mean(Xuse[:, j] > 0.5))
                log("INFO|" + tr("after rescale: {} pos (>0.5) = {:.1f}% of cells", m, 100.0 * frac))
            adata = sm.tl.phenotype_cells(adata, phenotype=wf, label=label_key, gate=0.5)
            # scimap uses "Unknown" for cells that match no rule; keep them on
            # the plot as Other so typical-only templates don't pretend full coverage.
            lab = adata.obs[label_key].astype(str)
            lab = lab.replace({"Unknown": "Other", "nan": "Other", "None": "Other"})
            lab = lab.where(lab.notna() & (lab.str.strip() != ""), other="Other")
            adata.obs[label_key] = lab
            vc = adata.obs[label_key].astype(str).value_counts()
            n_other = int(vc.get("Other", 0))
            log(
                "INFO|"
                + tr(
                    "phenotype_cells done: {} (Other/unmatched={}, {:.1f}%)",
                    vc.to_dict(),
                    n_other,
                    100.0 * n_other / max(adata.n_obs, 1),
                )
            )
        except Exception as e:
            log("ERROR|" + tr("phenotype workflow failed: {}", e))
            traceback.print_exc()
            return 6
    else:
        # QuPath Phenotype Caller combo classes; merge rare → Other
        labels = adata.obs["classification"].astype(str).copy()
        n_before = int(labels.nunique())
        if min_class_count > 0:
            counts = labels.value_counts()
            rare = set(counts[counts < min_class_count].index.astype(str))
            if rare:
                labels = labels.where(~labels.isin(rare), other="Other")
                log(
                    "INFO|"
                    + tr("merged {} rare QuPath classes (<{} cells) into Other", len(rare), min_class_count)
                )
        adata.obs[label_key] = labels
        log(
            "INFO|"
            + tr(
                "using classification as {}: {} raw combos → {} plotted classes",
                label_key,
                n_before,
                adata.obs[label_key].nunique(),
            )
        )

    n_labels = int(adata.obs[label_key].nunique())
    log("INFO|" + tr("n_cells={} n_labels={}", adata.n_obs, n_labels))

    # ---- figures ----------------------------------------------------------
    log("STAGE|" + tr("Building figures"))
    import matplotlib

    matplotlib.use("Agg")
    import matplotlib.pyplot as plt

    heatmap_path = os.path.join(outdir, "heatmap.png")
    spatial_path = os.path.join(outdir, "spatial_phenotype.png")
    umap_path = os.path.join(outdir, "umap.png")
    interaction_path = os.path.join(outdir, "interaction.png")
    labels_path = os.path.join(outdir, "cluster_labels.csv")

    try:
        log("INFO|" + tr("heatmap"))
        sm.pl.heatmap(
            adata,
            groupBy=label_key,
            standardScale=None if thr else "column",
            showPrevalence=True,
            figsize=(max(5, len(markers) * 0.55), max(3, n_labels * 0.35)),
            vmin=0 if thr else None,
            vmax=1 if thr else None,
            saveDir=outdir,
            fileName="heatmap.png",
        )
        plt.close("all")
    except Exception as e:
        log("WARN|" + tr("scimap heatmap failed ({}); writing fallback", e))
        traceback.print_exc()
        try:
            means = (
                pd.DataFrame(adata.X, columns=markers)
                .assign(**{label_key: adata.obs[label_key].values})
                .groupby(label_key)
                .mean()
            )
            fig, ax = plt.subplots(figsize=(max(4, means.shape[1] * 0.6), max(3, means.shape[0] * 0.4)))
            im = ax.imshow(means.to_numpy(), aspect="auto", cmap="vlag")
            ax.set_xticks(range(len(means.columns)))
            ax.set_xticklabels(means.columns, rotation=45, ha="right")
            ax.set_yticks(range(len(means.index)))
            ax.set_yticklabels(means.index)
            ax.set_title("Mean marker expression by phenotype")
            fig.colorbar(im, ax=ax, fraction=0.046)
            fig.tight_layout()
            fig.savefig(heatmap_path, dpi=150)
            plt.close(fig)
        except Exception as e2:
            log("ERROR|" + tr("fallback heatmap failed: {}", e2))

    try:
        log("INFO|" + tr("spatial scatter (equal µm axes, Y down like QuPath)"))
        x = adata.obs["X_centroid"].to_numpy(dtype=float)
        y = adata.obs["Y_centroid"].to_numpy(dtype=float)
        labels = adata.obs[label_key].astype(str)
        xmin, xmax = float(np.nanmin(x)), float(np.nanmax(x))
        ymin, ymax = float(np.nanmin(y)), float(np.nanmax(y))
        dx = max(xmax - xmin, 1e-6)
        dy = max(ymax - ymin, 1e-6)
        # Figure size follows tissue aspect so the frame matches QuPath, not a fixed square.
        base = 6.0
        if dx >= dy:
            fig_w, fig_h = base, base * (dy / dx)
        else:
            fig_w, fig_h = base * (dx / dy), base
        fig_w = max(fig_w, 3.5)
        fig_h = max(fig_h, 3.5)
        fig, ax = plt.subplots(figsize=(fig_w + 2.2, fig_h))
        # Stable order: named phenotypes first, Other last
        cats = sorted(labels.unique(), key=lambda c: (str(c) == "Other", str(c)))
        cmap = plt.get_cmap("tab10")
        for i, cat in enumerate(cats):
            mask = labels.values == cat
            ax.scatter(
                x[mask],
                y[mask],
                s=1.8,
                c=[cmap(i % 10)],
                label=f"{cat} (n={int(mask.sum())})",
                linewidths=0,
                alpha=0.9,
                rasterized=True,
            )
        pad_x, pad_y = 0.02 * dx, 0.02 * dy
        ax.set_xlim(xmin - pad_x, xmax + pad_x)
        # QuPath image coordinates: origin top-left, Y increases downward
        ax.set_ylim(ymax + pad_y, ymin - pad_y)
        ax.set_aspect("equal", adjustable="box")
        ax.set_xlabel("X (µm)")
        ax.set_ylabel("Y (µm)")
        ax.set_title(label_key)
        ax.legend(
            markerscale=4,
            fontsize=7,
            loc="center left",
            bbox_to_anchor=(1.02, 0.5),
            frameon=False,
        )
        fig.tight_layout()
        fig.savefig(spatial_path, dpi=200, bbox_inches="tight")
        plt.close(fig)
    except Exception as e:
        log("WARN|" + tr("spatial plot failed ({}); trying scimap fallback", e))
        traceback.print_exc()
        try:
            sm.pl.spatial_scatterPlot(
                adata,
                colorBy=[label_key],
                figsize=(5, 5),
                s=1.2,
                fontsize=6,
                catCmap="Set1",
                saveDir=outdir,
                fileName="spatial_phenotype.png",
            )
            plt.close("all")
        except Exception as e2:
            log("ERROR|" + tr("scimap spatial failed: {}", e2))
            try:
                fig, ax = plt.subplots(figsize=(5, 5))
                cats = adata.obs[label_key].astype("category")
                for cat in cats.cat.categories:
                    mask = cats == cat
                    ax.scatter(
                        adata.obs.loc[mask, "X_centroid"],
                        adata.obs.loc[mask, "Y_centroid"],
                        s=2,
                        label=str(cat),
                    )
                ax.set_aspect("equal", adjustable="box")
                ax.set_ylim(ax.get_ylim()[::-1])
                ax.set_xlabel("X (µm)")
                ax.set_ylabel("Y (µm)")
                ax.set_title("Spatial phenotype")
                ax.legend(markerscale=3, fontsize=6, loc="best")
                fig.tight_layout()
                fig.savefig(spatial_path, dpi=150)
                plt.close(fig)
            except Exception as e3:
                log("ERROR|" + tr("fallback spatial failed: {}", e3))

    umap_coords = None  # per-cell UMAP, in adata.obs order, for cluster_labels.csv
    if do_umap:
        try:
            log("INFO|" + tr("UMAP via scimap (no PCA — ~6 markers is already low-D)"))
            # Same idea as run_scimap_clustering.py. scRNA-seq needs PCA because
            # gene space is huge; multiplex IF does not.
            adata = sm.tl.umap(adata, use_raw=False, log=False, random_state=0)
            coords = None
            for key in ("X_umap", "umap"):
                if key in adata.obsm:
                    coords = np.asarray(adata.obsm[key])
                    break
            if coords is None:
                raise KeyError("UMAP coordinates missing after sm.tl.umap")
            umap_coords = coords
            import seaborn as sns

            phenotypes = adata.obs[label_key].astype(str)
            order = phenotypes.value_counts().index.tolist()
            palette = dict(
                zip(order, sns.color_palette("Set1", n_colors=max(len(order), 1)))
            )
            fig, ax = plt.subplots(figsize=(8, 5.5))
            for phenotype in order:
                mask = phenotypes.values == phenotype
                ax.scatter(
                    coords[mask, 0],
                    coords[mask, 1],
                    s=8,
                    c=[palette[phenotype]],
                    alpha=0.85,
                    linewidths=0,
                    label=f"{phenotype} (n={int(mask.sum())})",
                    rasterized=True,
                )
            ax.set_xlabel("UMAP-1")
            ax.set_ylabel("UMAP-2")
            ax.set_title(label_key)
            ax.set_xticks([])
            ax.set_yticks([])
            ax.legend(
                title="Phenotype",
                loc="center left",
                bbox_to_anchor=(1.02, 0.5),
                frameon=True,
                fontsize=8,
                markerscale=2,
            )
            fig.tight_layout()
            fig.savefig(umap_path, dpi=200, bbox_inches="tight")
            plt.close(fig)
        except Exception as e:
            log("WARN|" + tr("scimap UMAP failed ({}); trying scanpy fallback", e))
            traceback.print_exc()
            try:
                import scanpy as sc

                sc.pp.neighbors(adata, n_neighbors=15, use_rep="X")
                sc.tl.umap(adata)
                umap_coords = np.asarray(adata.obsm["X_umap"])
                fig, ax = plt.subplots(figsize=(5, 4))
                sc.pl.umap(
                    adata,
                    color=label_key,
                    ax=ax,
                    show=False,
                    legend_loc="right margin",
                    legend_fontsize=6,
                )
                fig.tight_layout()
                fig.savefig(umap_path, dpi=150)
                plt.close(fig)
            except Exception as e2:
                log("WARN|" + tr("UMAP skipped: {}", e2))
                traceback.print_exc()

    if do_interaction and n_labels >= 2:
        try:
            log("INFO|" + tr("spatial interaction radius={}", radius_um))
            adata = sm.tl.spatial_interaction(
                adata, method="radius", radius=radius_um, phenotype=label_key, imageid="imageid"
            )
            sm.pl.spatial_interaction(
                adata,
                summarize_plot=True,
                row_cluster=True,
                figsize=(max(4, n_labels * 0.45), max(4, n_labels * 0.45)),
                saveDir=outdir,
                fileName="interaction.png",
            )
            plt.close("all")
        except Exception as e:
            log("WARN|" + tr("interaction skipped: {}", e))
            traceback.print_exc()

    # Labels for QuPath write-back (no quoting surprises for UUIDs). UMAP
    # columns are empty when UMAP was not run, so the viewer can tell.
    if umap_coords is not None and len(umap_coords) != adata.n_obs:
        log("WARN|" + tr("UMAP has {} rows for {} cells; not written", len(umap_coords), adata.n_obs))
        umap_coords = None
    with open(labels_path, "w", encoding="utf-8", newline="") as f:
        w = csv.writer(f)
        w.writerow(["cell_id", "cluster", "umap_x", "umap_y"])
        ids = adata.obs["cell_id"].astype(str).values
        labs = adata.obs[label_key].astype(str).values
        for i, (cid, lab) in enumerate(zip(ids, labs)):
            if umap_coords is None:
                w.writerow([cid, lab, "", ""])
            else:
                w.writerow([cid, lab, f"{umap_coords[i, 0]:.6g}", f"{umap_coords[i, 1]:.6g}"])

    # Mean marker intensity per cluster — this is how you assign biological names
    # (e.g. high CK → tumour, high CD8 → T cell). Leiden IDs themselves are arbitrary.
    try:
        summary_path = os.path.join(outdir, "cluster_summary.csv")
        expr = pd.DataFrame(np.asarray(adata.X), columns=markers)
        expr[label_key] = adata.obs[label_key].astype(str).values
        means = expr.groupby(label_key, sort=True).mean()
        counts = expr.groupby(label_key, sort=True).size().rename("n_cells")
        # Rank markers within each cluster to suggest a short label
        hints = []
        for cl in means.index.astype(str):
            row = means.loc[cl]
            top = row.sort_values(ascending=False).head(min(3, len(row)))
            hint = "+".join([f"{m}↑" for m in top.index.tolist()])
            hints.append(hint)
        out = means.copy()
        out.insert(0, "n_cells", counts.reindex(means.index).values)
        out.insert(1, "top_markers", hints)
        out.to_csv(summary_path)
        log("INFO|" + tr("wrote cluster_summary.csv ({} clusters)", len(means)))
        for cl, hint in zip(means.index.astype(str), hints):
            n = int(counts.get(cl, 0))
            log("INFO|" + tr("cluster {}: n={}  suggest≈ {}", cl, n, hint))
    except Exception as e:
        log("WARN|" + tr("cluster_summary failed: {}", e))
        traceback.print_exc()

    log(f"DONE|{outdir}")
    for name in (
        "heatmap.png",
        "spatial_phenotype.png",
        "umap.png",
        "interaction.png",
        "cluster_labels.csv",
        "cluster_summary.csv",
    ):
        p = os.path.join(outdir, name)
        if os.path.isfile(p):
            log(f"FILE|{name}")
    log("STAGE|" + tr("Done"))
    return 0


if __name__ == "__main__":
    if len(sys.argv) < 2:
        print("Usage: scimap_run.py <work_dir>", flush=True)
        sys.exit(1)
    try:
        sys.exit(main(sys.argv[1]))
    except Exception:
        traceback.print_exc()
        sys.exit(1)
