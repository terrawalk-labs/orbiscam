#include <opencv2/core.hpp>
#if CV_VERSION_MAJOR >= 5
#include <opencv2/features.hpp>
#include <opencv2/geometry/2d.hpp>
#else
#include <opencv2/features2d.hpp>
#endif
#include <opencv2/imgproc.hpp>
#include <opencv2/imgproc/detail/gcgraph.hpp>
#include <algorithm>
#include <array>
#include <cmath>
#include <mutex>
#include <deque>
#include <functional>
#include <vector>

// The registration and colour fields live in the source image, so neither
// the longitude cut nor the singularity at the poles splits a constraint.
namespace sphere {
using namespace cv;
using std::vector;
using V = Vec3f;
using P = Point2f;
using R = Matx33f;
using Progress = std::function<void(int, int)>;

// A finer source mesh handles nearby objects without pulling a whole cabinet.
constexpr int NX = 13, NY = 17, N = NX * NY;
constexpr float focal = 218.f;  // pixels per radian on the matching plane
constexpr float pi = float(CV_PI);
static float clamp(float x, float lo, float hi) { return std::clamp(x, lo, hi); }
static V unit(V a) { return a * (1.f / std::sqrt(a.dot(a))); }

struct Cell {
    int index;
    float w[4];
    Cell(float x, float y, int width, int height) {
        x = clamp(x * (NX - 1) / width, 0, NX - 1.001f);
        y = clamp(y * (NY - 1) / height, 0, NY - 1.001f);
        index = int(y) * NX + int(x);
        x -= int(x);
        y -= int(y);
        w[0] = (1 - x) * (1 - y);
        w[1] = x * (1 - y);
        w[2] = (1 - x) * y;
        w[3] = x * y;
    }
    int at(int k) const { return index + (k & 1) + (k >> 1) * NX; }
    template <class T>
    T get(const T* a) const {
        return a[index] * w[0] + a[index + 1] * w[1] + a[index + NX] * w[2] + a[index + NX + 1] * w[3];
    }
};

struct Camera {
    Mat image, gray;
    R worldToCamera;
    float fx, fy, pivot;
    P warp[N]{};
    V light[N]{};
    V axis() const { return V(worldToCamera(2, 0), worldToCamera(2, 1), worldToCamera(2, 2)); }
    Cell cell(P p) const { return Cell(p.x, p.y, image.cols, image.rows); }
    P project(V ray) const {
        V v = worldToCamera * ray;
        if (v[2] < pivot + 0.1f) return {-10000, -10000};
        float inv = 1.f / (v[2] - pivot);
        return {image.cols * .5f + fx * v[0] * inv, image.rows * .5f + fy * v[1] * inv};
    }
    bool inside(P p, float pad = 0) const {
        return p.x >= pad && p.y >= pad && p.x < image.cols - 1 - pad && p.y < image.rows - 1 - pad;
    }
    // Tracks constrain the correction at the observed source position.
    // Invert that field with a second lookup when a large correction moves
    // the sample across mesh cells. Keep cut evaluation and rendering identical.
    P corrected(P p) const {
        P d = cell(p).get(warp);
        P next = cell(p + d).get(warp);
        return p + (d + next) * .5f;
    }
    V color(P p) const {
        int x = int(p.x), y = int(p.y);
        float a = p.x - x, b = p.y - y;
        const Vec3b *u = image.ptr<Vec3b>(y) + x, *v = image.ptr<Vec3b>(y + 1) + x;
        return (V(u[0]) * (1 - a) + V(u[1]) * a) * (1 - b) + (V(v[0]) * (1 - a) + V(v[1]) * a) * b;
    }
};

struct Plane {
    V normal, right, down;
    Plane(const Camera& a, const Camera& b) {
        normal = unit(a.axis() + b.axis());
        right = unit(b.axis() - a.axis());
        down = normal.cross(right);
    }
    V ray(P p) const { return unit(normal * focal + right * (p.x - 180) + down * (p.y - 210)); }
};

// A track relates two source locations through the local Jacobian of each
// projection. Unknowns are offsets in source pixels, errors in tangent pixels.
struct Side {
    int id;
    Cell cell;
    Matx22f inverse;
    Side(int i, const Camera& c, const Plane& plane, P p)
        : id(i), cell(c.cell(c.project(plane.ray(p)))) {
        P src = c.project(plane.ray(p));
        P dx = c.project(plane.ray(p + P(1, 0))) - src;
        P dy = c.project(plane.ray(p + P(0, 1))) - src;
        inverse = Matx22f(dx.x, dy.x, dx.y, dy.y).inv();
    }
    P eval(const vector<P>& x) const {
        P p = cell.get(x.data() + id * N);
        return {inverse(0, 0) * p.x + inverse(0, 1) * p.y, inverse(1, 0) * p.x + inverse(1, 1) * p.y};
    }
    void add(vector<P>& dst, P value) const {
        P t(inverse(0, 0) * value.x + inverse(1, 0) * value.y,
            inverse(0, 1) * value.x + inverse(1, 1) * value.y);
        for (int k = 0; k < 4; k++) dst[id * N + cell.at(k)] += t * cell.w[k];
    }
};

struct Track {
    Side a, b;
    P delta;
    float confidence, weight;
    P residual(const vector<P>& x) const { return a.eval(x) - b.eval(x) - delta; }
};

static Mat patch(const Camera& c, const Plane& plane, Mat& mask, bool warped = false) {
    Mat map(420, 360, CV_32FC2);
    mask.create(map.size(), CV_8U);
    for (int y = 0; y < map.rows; y++)
        for (int x = 0; x < map.cols; x++) {
            P p = c.project(plane.ray(P(x, y)));
            if (warped && c.inside(p, -.28f * std::min(c.image.cols, c.image.rows))) p = c.corrected(p);
            mask.at<uchar>(y, x) = c.inside(p, 6) ? 255 : 0;
            map.at<P>(y, x) = p;
        }
    Mat out;
    remap(c.gray, out, map, noArray(), INTER_LINEAR, BORDER_REPLICATE);
    GaussianBlur(out, out, Size(3, 3), 0.7);
    return out;
}

static float subpixel(float a, float b, float c) {
    float curvature = 2 * b - a - c;
    return curvature > 1e-5f ? clamp(.5f * (c - a) / curvature, -.5f, .5f) : 0;
}

// Looking down, a hand-held sweep changes both scale and viewpoint on
// nearby objects. Match scale-invariant features even outside the predicted
// overlap, then project their positions into the same tangent frame as NCC.
struct Features {
    vector<KeyPoint> keys;
    Mat descriptors;
    float scale;
    Mat thumbnail(const Camera& c) {
        scale = std::min(1.f, 800.f / std::max(c.image.cols, c.image.rows));
        Mat small;
        resize(c.gray, small, Size(), scale, scale, INTER_AREA);
        return small;
    }
    void detect(const Camera& c, bool prepare = false);
    void extract(const Mat& small) {
        SIFT::create(1000, 3, .018)->detectAndCompute(small, noArray(), keys, descriptors);
    }
    void select(const Camera& c, const Camera& neighbor, const Plane& plane, vector<P>& points,
                Mat& desc) const {
        for (int k = 0; k < int(keys.size()); k++) {
            P p = (keys[k].pt + P(.5, .5)) * (1.f / scale) - P(.5, .5);
            float x = (p.x - c.image.cols * .5f) / c.fx, y = (p.y - c.image.rows * .5f) / c.fy;
            float radius = x * x + y * y,
                  d = (std::sqrt(1 + radius * (1 - c.pivot * c.pivot)) - c.pivot) / (1 + radius);
            V ray = c.worldToCamera.t() * V(x * d, y * d, c.pivot + d);
            if (!neighbor.inside(neighbor.project(ray), -.37f * neighbor.image.cols)) continue;
            float f = focal / ray.dot(plane.normal);
            points.emplace_back(180 + f * ray.dot(plane.right), 210 + f * ray.dot(plane.down));
            desc.push_back(descriptors.row(k));
        }
    }
};

// ~1 MiB per entry including the exact thumbnail. Avoid path or index keys:
// a retake may reuse both. No full-size image or JNI pointer survives a call.
struct Prepared {
    Mat thumb;
    Features features;
};
static std::mutex preparedMutex;
static std::deque<Prepared> prepared;
static unsigned generation = 0;

static void clearPrepared() {
    std::lock_guard<std::mutex> lock(preparedMutex);
    prepared.clear();
    ++generation;
}

void Features::detect(const Camera& c, bool prepare) {
    unsigned epoch;
    Mat small = thumbnail(c);
    {
        std::lock_guard<std::mutex> lock(preparedMutex);
        epoch = generation;
        for (const auto& entry : prepared) {
            if (entry.thumb.size() == small.size() && entry.features.scale == scale &&
                norm(entry.thumb, small, NORM_INF) == 0) {
                *this = entry.features;
                return;
            }
        }
    }
    extract(small);
    if (prepare) {
        std::lock_guard<std::mutex> lock(preparedMutex);
        if (epoch != generation) return;
        if (prepared.size() >= 32) prepared.pop_front();
        prepared.push_back({small, *this});
    }
}

static void anchors(const vector<Camera>& cams, const vector<Features>& features, int i, int j,
                    vector<Track>& tracks) {
    auto& a = cams[i];
    auto& b = cams[j];
    Plane plane(a, b);
    vector<P> pa, pb;
    Mat da, db;
    features[i].select(a, b, plane, pa, da);
    features[j].select(b, a, plane, pb, db);
    if (da.rows < 4 || db.rows < 4) return;
    vector<vector<DMatch>> matches;
    BFMatcher(NORM_L2).knnMatch(da, db, matches, 2);
    vector<P> left, right;
    for (auto& row : matches) {
        if (row.size() < 2 || row[0].distance > .76f * row[1].distance) continue;
        P p = pa[row[0].queryIdx], q = pb[row[0].trainIdx];
        if (norm(p - q) > 155) continue;
        bool duplicate = false;
        for (int k = 0; k < int(left.size()); k++)
            if (norm(p - left[k]) < 3 || norm(q - right[k]) < 3) {
                duplicate = true;
                break;
            }
        if (!duplicate) {
            left.push_back(p);
            right.push_back(q);
        }
    }
    for (int k = 0; k < int(left.size()); k++) {
        P p = left[k], q = right[k];
        int support = 0;
        for (int t = 0; t < int(left.size()); t++) {
            P u = p - left[t], v = q - right[t];
            if (norm(u) < 105 && norm(u - v) < 3 + .12 * norm(u)) support++;
        }
        if (support >= 4)
            tracks.push_back({Side(i, a, plane, p), Side(j, b, plane, q), p - q, 3.f, 1});
    }
}

static void match(const vector<Camera>& cams, int i, int j, vector<Track>& tracks,
                  vector<std::pair<P, P>>* pairs = nullptr) {
    const auto& a = cams[i];
    const auto& b = cams[j];
    Plane plane(a, b);
    Mat ma, mb;
    Mat left = patch(a, plane, ma), right = patch(b, plane, mb);
    Mat kernel = getStructuringElement(MORPH_RECT, Size(15, 15));
    erode(ma, ma, kernel);
    erode(mb, mb, kernel);
    Mat common = ma & mb;
    if (countNonZero(common) < 500) return;
    if (!pairs) {
        Mat wide;
        dilate(mb, wide, getStructuringElement(MORPH_RECT, Size(35, 35)));
        common = ma & wide;
    }

    vector<P> keys;
    goodFeaturesToTrack(left, keys, pairs ? 125 : 140, 0.0004, pairs ? 9 : 7, common, 5);
    // Keep strong corners distributed across the overlap. Seed a broad search
    // before using nearby matches to predict disparities for weaker corners.
    int occupancy[14][12]{};
    vector<P> deferred, seeds;
    for (P p : keys) {
        int n = ++occupancy[int(p.y) / 30][int(p.x) / 30];
        if (n <= 2)
            seeds.push_back(p);
        else if (n <= 10)
            deferred.push_back(p);
    }
    keys = seeds;
    keys.insert(keys.end(), deferred.begin(), deferred.end());
    Mat smallA, smallB, validB;
    if (!pairs) {
        resize(left, smallA, Size(), .5, .5, INTER_AREA);
        resize(right, smallB, Size(), .5, .5, INTER_AREA);
        resize(mb, validB, Size(), .5, .5, INTER_NEAREST);
    }
    vector<Track> candidates;
    vector<P> locations;
    // Exclude template centres that cannot pass the overlap mask.
    // Preserve one neighbour for subpixel peak interpolation.
    Rect support = boundingRect(mb);
    constexpr int rad = 8;
    support += Size(2 * (rad + 1), 2 * (rad + 1));
    support -= Point(rad + 1, rad + 1);
    for (P p : keys) {
        int search = 55;
        Point shift{};
        if (!pairs && candidates.size() >= 5) {
            float nearest = 45 * 45;
            P predicted{};
            for (size_t k = 0; k < candidates.size(); k++) {
                P d = p - locations[k];
                if (d.dot(d) < nearest) {
                    nearest = d.dot(d);
                    predicted = candidates[k].delta;
                }
            }
            int votes = 0;
            for (size_t k = 0; k < candidates.size(); k++)
                if (norm(p - locations[k]) < 65 && norm(predicted - candidates[k].delta) < 4) votes++;
            if (votes >= 3 && nearest < 45 * 45) {
                search = 16;
                shift = Point(cvRound(-predicted.x), cvRound(-predicted.y));
            }
        }
        int x = int(p.x), y = int(p.y);
        if (x < rad || y < rad || x >= left.cols - rad || y >= left.rows - rad) continue;
        if (!pairs && search > 16) {
            // Search at half resolution, then verify the best hypothesis at
            // full resolution. Reject repeated textures at the wide scale too.
            Point center(x / 2, y / 2);
            Rect pattern(center - Point(4, 4), Size(9, 9));
            Rect region = (pattern + Size(56, 56) - Point(28, 28)) & Rect(Point(), smallB.size());
            Mat coarse;
            matchTemplate(smallB(region), smallA(pattern), coarse, TM_CCOEFF_NORMED);
            Point origin = region.tl() + Point(4, 4), peak;
            coarse.setTo(-1, validB(Rect(origin, coarse.size())) == 0);
            double best, second;
            minMaxLoc(coarse, nullptr, &best, nullptr, &peak);
            if (best < .62) continue;
            rectangle(coarse, Rect(peak - Point(2, 2), Size(5, 5)), Scalar(-1), FILLED);
            minMaxLoc(coarse, nullptr, &second);
            if (best - second < .036) continue;
            shift = (origin + peak - center) * 2;
            search = 6;
        }
        Rect tpl(x - rad, y - rad, 2 * rad + 1, 2 * rad + 1);
        Rect region = (tpl + shift + Size(2 * search, 2 * search) - Point(search, search)) &
                      Rect(Point(), right.size()) & support;
        if (region.width < tpl.width || region.height < tpl.height) continue;
        Mat score;
        matchTemplate(right(region), left(tpl), score, TM_CCOEFF_NORMED);
        Point origin = region.tl() + Point(rad, rad);
        score.setTo(-1, mb(Rect(origin, score.size())) == 0);
        Point peak;
        double best;
        minMaxLoc(score, nullptr, &best, nullptr, &peak);
        if (best < .73 || peak.x < 1 || peak.y < 1 || peak.x >= score.cols - 1 ||
            peak.y >= score.rows - 1)
            continue;
        P correction(
            subpixel(score.at<float>(peak - Point(1, 0)), best, score.at<float>(peak + Point(1, 0))),
            subpixel(score.at<float>(peak - Point(0, 1)), best, score.at<float>(peak + Point(0, 1))));
        rectangle(score, Rect(peak - Point(4, 4), Size(9, 9)), Scalar(-1), FILLED);
        double second;
        minMaxLoc(score, nullptr, &second);
        if (best - second < std::max(.018, .18 * (1 - second))) continue;
        // A flat template can yield a perfect normalised score. Reject it,
        // along with many-to-one matches on repeating patterns.
        if (!pairs) {
            Rect back = (tpl + Size(16, 16) - Point(8, 8)) & Rect(Point(), left.size());
            Mat reverse;
            matchTemplate(left(back), right(Rect(peak + region.tl(), tpl.size())), reverse,
                          TM_CCOEFF_NORMED);
            Point bestBack;
            minMaxLoc(reverse, nullptr, nullptr, nullptr, &bestBack);
            if (norm(bestBack + back.tl() - tpl.tl()) > 1.5) continue;
        }
        P q = P(peak + origin) + correction;
        locations.push_back(p);
        candidates.push_back(
            {Side(i, a, plane, p), Side(j, b, plane, q), p - q, float(best * best), 1});
    }
    // Require neighbouring support. A repeated window must not move an entire wall.
    vector<Track> accepted;
    for (const auto& t : candidates) {
        int support = 0;
        for (const auto& u : candidates) {
            P d = t.delta - u.delta;
            P separation = locations[&t - candidates.data()] - locations[&u - candidates.data()];
            if (d.dot(d) < 19 && separation.dot(separation) < 95 * 95) support++;
        }
        if (support >= (pairs ? 4 : 3)) {
            accepted.push_back(t);
            if (pairs) {
                P p = locations[&t - candidates.data()];
                pairs->emplace_back(b.project(plane.ray(p)), b.project(plane.ray(p - t.delta)));
            }
        }
    }
    if (accepted.size() >= 4) tracks.insert(tracks.end(), accepted.begin(), accepted.end());
}

// Compare both observations in the CURRENT view. A feature that lands to
// the left of its prediction asks the operator to shift the lens left.
// Scale change needs spatially distributed evidence, unlike lateral drift.
static Vec4f guidance(const vector<Camera>& cams) {
    float cosine = cams[0].axis().dot(cams[1].axis());
    if (!std::isfinite(cosine)) return {};
    if (cosine < .61f || cosine > .995f) return {};
    vector<Track> tracks;
    vector<std::pair<P, P>> pairs;
    match(cams, 0, 1, tracks, &pairs);
    if (pairs.size() < 8) return {};
    const auto& c = cams[1];
    P center(c.image.cols * .5f, c.image.rows * .5f);
    P mean{}, delta{};
    vector<float> xs, ys;
    for (auto& [p, q] : pairs) {
        p = P((p.x - center.x) / c.fx, (p.y - center.y) / c.fy);
        q = P((q.x - center.x) / c.fx, (q.y - center.y) / c.fy) - p;
        xs.push_back(q.x);
        ys.push_back(q.y);
    }
    auto median = [](vector<float>& values) {
        auto it = values.begin() + values.size() / 2;
        std::nth_element(values.begin(), it, values.end());
        return *it;
    };
    // A real depth change produces *different* shifts across the picture.
    // Estimate radial motion first so a coherent expansion isn't discarded
    // by the lateral outlier gate.
    vector<float> slopes;
    for (size_t i = 0; i < pairs.size(); i++)
        for (size_t j = 0; j < i; j++) {
            P axis = pairs[i].first - pairs[j].first;
            float len2 = axis.dot(axis);
            if (len2 > .045f) slopes.push_back(axis.dot(pairs[i].second - pairs[j].second) / len2);
        }
    float initial = slopes.size() >= 10 ? median(slopes) : 0;
    for (size_t i = 0; i < pairs.size(); i++) {
        xs[i] -= initial * pairs[i].first.x;
        ys[i] -= initial * pairs[i].first.y;
    }
    P mid(median(xs), median(ys));
    int n = 0;
    for (const auto& [p, d] : pairs)
        if (norm(d - mid - p * initial) < .035) {
            mean += p;
            delta += d;
            n++;
        }
    if (n < 8 || n * 3 < int(pairs.size()) * 2) return {};
    mean *= 1.f / n;
    delta *= 1.f / n;
    float spread = 0, slope = 0;
    for (const auto& [p, d] : pairs)
        if (norm(d - mid - p * initial) < .035) {
            spread += (p - mean).dot(p - mean);
            slope += (p - mean).dot(d - delta);
        }
    if (spread / n < .004f) return {};
    float zoom = spread / n > .02f ? slope / spread : 0;
    if (std::abs(zoom) > .18f) return {};
    P move = delta - mean * zoom;
    float scatter = 0;
    for (const auto& [p, d] : pairs)
        if (norm(d - mid - p * initial) < .035) {
            P diff = d - move - p * zoom;
            scatter += diff.dot(diff);
        }
    if (scatter / n > .0004f) return {};
    return Vec4f(move.x, move.y, zoom, float(n));
}

// Look for residual offsets across extended edges after the first fit. These
// are 1D constraints only: a counter edge says nothing about motion along it.
static void refineEdges(const vector<Camera>& cams, int i, int j, vector<Track>& tracks) {
    auto& a = cams[i];
    auto& b = cams[j];
    Plane plane(a, b);
    Mat ma, mb;
    Mat left = patch(a, plane, ma, true), right = patch(b, plane, mb, true);
    Mat common = ma & mb;

    if (countNonZero(common) < 800) return;
    Mat ga, gb;
    auto gradient = [](const Mat& src, Mat& out) {
        Mat g[2];
        Sobel(src, g[0], CV_32F, 1, 0, 3, .125);
        Sobel(src, g[1], CV_32F, 0, 1, 3, .125);
        merge(g, 2, out);
    };
    gradient(left, ga);
    gradient(right, gb);
    auto search = [&](P x, P n, const Mat& src, const Mat& dst, const Mat& mask, float& quality) {
        float best = 0;
        int shift = 0;
        P t(-n.y, n.x);
        float scores[43]{};
        for (int step = -21; step <= 21; step++) {
            P y = x + n * float(step);
            if (y.x < 6 || y.y < 6 || y.x >= dst.cols - 6 || y.y >= dst.rows - 6 || !mask.at<uchar>(y))
                continue;
            P g = dst.at<P>(y);
            if (g.dot(n) < 2 || g.dot(n) * g.dot(n) < .80f * g.dot(g)) continue;
            float xx = 0, yy = 0, xy = 0;
            for (int v : {-3, 0, 3})
                for (int u = -3; u <= 3; u++) {
                    P d = t * float(v) + n * float(u);
                    P l = src.at<P>(x + d), r = dst.at<P>(y + d);
                    xx += l.dot(l);
                    yy += r.dot(r);
                    xy += l.dot(r);
                }
            float score = 2 * xy / (xx + yy + 1) / (1 + .0008f * step * step);
            scores[step + 21] = score;
            if (score > best) {
                best = score;
                shift = step;
            }
        }
        quality = best;
        if (best < .64f || std::abs(shift) == 21) return 100.f;
        for (int k = 0; k < 43; k++)
            if (abs(k - shift - 21) > 3 && scores[k] > best * .94f) return 100.f;
        return shift + subpixel(scores[shift + 20], best, scores[shift + 22]);
    };
    for (int y = 6; y < ga.rows - 13; y += 8)
        for (int x = 6; x < ga.cols - 13; x += 8) {
            float peak = 16;
            P p, n;
            for (int v = y; v < y + 8; v++)
                for (int u = x; u < x + 8; u++) {
                    if (!common.at<uchar>(v, u)) continue;
                    P g = ga.at<P>(v, u);
                    if (g.dot(g) > peak) {
                        peak = g.dot(g);
                        p = P(u, v);
                        n = g;
                    }
                }
            if (peak <= 16) continue;
            n *= 1 / std::sqrt(peak);
            float score, rev;
            float offset = search(p, n, ga, gb, mb, score);
            if (offset > 21) continue;
            P q = p + n * offset;
            if (q.x < 6 || q.y < 6 || q.x >= gb.cols - 6 || q.y >= gb.rows - 6) continue;
            if (std::abs(search(q, n, gb, ga, ma, rev) + offset) > 1.5) continue;
            Side first(i, a, plane, p), second(j, b, plane, q);
            Matx22f proj(n.x * n.x, n.x * n.y, n.y * n.x, n.y * n.y);
            first.inverse = proj * first.inverse;
            second.inverse = proj * second.inverse;
            tracks.push_back({first, second, p - q, score * rev, 1});
        }
}

// Near a foreground corner a side view may contain only the end of a
// long edge in the downward view. Compare the signed contrast profile
// on both sides. Use a short extrapolation toward the side camera as
// an initial estimate only, then refit gradients on the warped overlap.
static void stitchBorders(const vector<Camera>& cams, int i, int j, vector<Track>& tracks) {
    auto& a = cams[i];
    auto& b = cams[j];
    Plane plane(a, b);
    Mat ma, mb;
    Mat l = patch(a, plane, ma, true), r = patch(b, plane, mb, true);
    struct Line {
        P p, t;
        float len;
    };
    auto detect = [](Mat im, Mat mask) {
        vector<Vec4f> lines;
        createLineSegmentDetector()->detect(im, lines);
        vector<Line> res;
        erode(mask, mask, getStructuringElement(MORPH_RECT, Size(7, 7)));
        for (auto line : lines) {
            P p(line[0], line[1]), q(line[2], line[3]), m = (p + q) * .5;
            float len = norm(q - p);
            if (len >= 32 && mask.at<uchar>(m) && m.x > 80 && m.x < 280)
                res.push_back({m, (q - p) / len, len});
        }
        return res;
    };
    auto A = detect(l, ma), B = detect(r, mb);
    float best = 1e9;
    Line first{}, second{};
    for (auto x : A)
        for (auto y : B) {
            if (x.t.dot(y.t) < .95) continue;
            P d = x.p - y.p;
            if (norm(d) > 82) continue;
            P n(-x.t.y, x.t.x);
            float offset = std::abs(n.dot(d));
            if (offset < 12 || offset > 57) continue;
            float diff = 0, contrast = 0;
            for (int t : {-8, 0, 8}) {
                float pl = 0, pr = 0;
                for (int u : {-10, -5, -2, 2, 5, 10}) {
                    P p = x.p + x.t * t + n * u, q = y.p + y.t * t + P(-y.t.y, y.t.x) * u;
                    if (p.x < 1 || p.y < 1 || p.x >= 359 || p.y >= 419 || q.x < 1 || q.y < 1 ||
                        q.x >= 359 || q.y >= 419) {
                        diff += 10000;
                        continue;
                    }
                    float vl = l.at<uchar>(p), vr = r.at<uchar>(q);
                    diff += std::abs(vl - vr);
                    pl += vl * (u > 0 ? 1 : -1);
                    pr += vr * (u > 0 ? 1 : -1);
                }
                contrast += std::min(std::abs(pl), std::abs(pr));
            }
            float score = diff / 18;
            if (contrast / 9 > 65 && y.len > 68 && x.len > 37 && score < best) {
                best = score;
                first = x;
                second = y;
            }
        }
    if (best > 32) return;
    if (std::abs(second.t.x) < .45f || second.len > 160 || second.len < first.len * .85f) return;
    float sign = second.t.x > 0 ? 1 : -1;
    second.p -= second.t * (sign * (second.len * .5f + std::min(first.len * .56f, 26.f)));
    float distance = float(norm(first.p - second.p));
    if (distance > 135) return;
    if (distance > 92) second.p = first.p + (second.p - first.p) * (92.f / distance);
    for (int k = -2; k <= 2; k++) {
        P p = first.p + first.t * float(k * 7), q = second.p + second.t * float(k * 7);
        tracks.push_back({Side(i, a, plane, p), Side(j, b, plane, q), p - q, 6, 1});
    }
}

static float dot(const vector<P>& a, const vector<P>& b) {
    double sum = 0;
    for (size_t i = 0; i < a.size(); i++) sum += a[i].dot(b[i]);
    return float(sum);
}

// Robust least squares, matrix-free conjugate gradients. Neighbour springs
// carry offsets across flat regions; a weak zero prior anchors disconnected views.
static void fit(vector<Camera>& cams, vector<Track>& tracks) {
    int count = int(cams.size()) * N;
    vector<P> x(count), r(count), p(count), ap(count);
    // Jacobians are in inverse source pixels. Scale the regularisation
    // with them so doubling input detail does not quadruple mesh stiffness.
    float scaleFactor = 1000.f / std::max(cams.front().image.rows, cams.front().image.cols);
    float stiffness = clamp(scaleFactor * scaleFactor, .1f, 2.f);
    auto apply = [&](const vector<P>& v, vector<P>& out) {
        for (int i = 0; i < count; i++) out[i] = v[i] * (.000035f * stiffness);
        auto spring = [&](int i, int j) {
            P d = (v[i] - v[j]) * (.009f * stiffness);
            out[i] += d;
            out[j] -= d;
        };
        for (int i = 0; i < count; i++) {
            if (i % NX) spring(i, i - 1);
            if (i % N >= NX) spring(i, i - NX);
        }
        // Penalise changes of slope more than a uniform local shear.
        auto bend = [&](int i, int step) {
            P d = ((v[i - step] - v[i]) + (v[i + step] - v[i])) * (.018f * stiffness);
            out[i - step] += d;
            out[i + step] += d;
            out[i] -= d * 2;
        };
        for (int i = 0; i < count; i++) {
            if (i % NX > 0 && i % NX < NX - 1) bend(i, 1);
            if (i % N >= NX && i % N < N - NX) bend(i, NX);
        }
        for (const auto& t : tracks) {
            P d = (t.a.eval(v) - t.b.eval(v)) * t.weight;
            t.a.add(out, d);
            t.b.add(out, -d);
        }
    };
    for (float scale : {9.f, 4.f, 2.f, 1.f}) {
        for (auto& t : tracks) {
            P d = t.residual(x);
            t.weight = t.confidence / std::sqrt(1 + d.dot(d) / (scale * scale));
        }
        apply(x, ap);
        for (int i = 0; i < count; i++) r[i] = -ap[i];
        for (const auto& t : tracks) {
            t.a.add(r, t.delta * t.weight);
            t.b.add(r, -t.delta * t.weight);
        }
        p = r;
        float rr = dot(r, r);
        for (int n = 0; n < 65 && rr > 1e-7f; n++) {
            apply(p, ap);
            float step = rr / std::max(dot(ap, p), 1e-12f);
            for (int i = 0; i < count; i++) {
                x[i] += p[i] * step;
                r[i] -= ap[i] * step;
            }
            float next = dot(r, r);
            for (int i = 0; i < count; i++) p[i] = r[i] + p[i] * (next / rr);
            rr = next;
        }
    }
    for (int i = 0; i < count; i++) {
        auto& cam = cams[i / N];
        float limit = .22f * std::min(cam.image.cols, cam.image.rows);
        cam.warp[i % N] = x[i] * std::min(1.f, limit / std::max(1.f, float(norm(x[i]))));
    }
}

struct Sphere {
    int w, h;
    vector<float> sx, cx;
    vector<float> sy, cy;
    Sphere(int width, int height, float center) : w(width), h(height), sx(w), cx(w), sy(h), cy(h) {
        for (int y = 0; y < h; y++) {
            float a = (.5f - (y + .5f) / h) * pi;
            sy[y] = std::sin(a);
            cy[y] = std::cos(a);
        }
        for (int x = 0; x < w; x++) {
            float a = center + ((x + .5f) / w - .5f) * (2 * pi);
            sx[x] = std::sin(a);
            cx[x] = std::cos(a);
        }
    }
    V ray(int x, int y) const { return V(sx[x] * cy[y], cx[x] * cy[y], sy[y]); }
};

struct Sample {
    int id;
    P src;
    V color;
    float cost;
};
struct Pixel {
    vector<Sample> samples;
    int label = -1;
    const Sample* find(int id) const {
        for (const auto& s : samples)
            if (s.id == id) return &s;
        return nullptr;
    }
};

static void illuminate(vector<Camera>& cams, vector<Pixel>& grid) {
    // Match only the overlapping content. Whole-frame averages confuse a
    // bright ceiling with a change of exposure. Clip outliers from parallax.
    for (int pass = 0; pass < 5; pass++) {
        struct Acc {
            V sum{};
            float weight = 0;
        };
        vector<Acc> stats(cams.size() * N);
        for (auto& px : grid) {
            if (px.samples.size() < 2) continue;
            V mean{};
            float total = 0;
            for (const auto& s : px.samples) {
                const auto& c = cams[s.id];
                float w = 1 / (1 + s.cost);
                mean += (s.color + c.cell(s.src).get(c.light)) * w;
                total += w;
            }
            mean *= 1 / total;
            for (auto& s : px.samples) {
                auto& c = cams[s.id];
                Cell cell = c.cell(s.src);
                V diff = mean - s.color - cell.get(c.light);
                float trust = 1 / (1 + diff.dot(diff) / 1600);
                for (int k = 0; k < 4; k++) {
                    auto& acc = stats[s.id * N + cell.at(k)];
                    float w = cell.w[k] * trust;
                    acc.sum += diff * w;
                    acc.weight += w;
                }
            }
        }
        for (int j = 0; j < int(cams.size()); j++) {
            V next[N];
            auto& c = cams[j];
            for (int i = 0; i < N; i++) {
                auto& a = stats[j * N + i];
                V sum = c.light[i] * a.weight + a.sum;
                float weight = a.weight + 2;
                for (int offset : {-NX, NX, -1, 1}) {
                    int n = i + offset;
                    if (n < 0 || n >= N || (std::abs(offset) == 1 && n / NX != i / NX)) continue;
                    sum += c.light[n] * 10;
                    weight += 10;
                }
                next[i] = sum * (1 / weight);
                for (int k = 0; k < 3; k++) next[i][k] = clamp(next[i][k], -42, 42);
            }
            std::copy(next, next + N, c.light);
        }
    }
    for (auto& px : grid)
        for (auto& s : px.samples) s.color += cams[s.id].cell(s.src).get(cams[s.id].light);
}

// Let a single view replace several fragmented regions in one cut. A pair
// swap cannot move a seam past a third view at a ring junction.
static void expand(vector<Pixel>& grid, const vector<int>& visible, int a, int w, int h,
                   vector<int>& index) {
    detail::GCGraph<float> graph(visible.size(), visible.size() * 4 + 2);
    for (int i : visible) index[i] = graph.addVtx();
    bool connected = false;
    for (int i : visible) {
        const auto& p = grid[i];
        int u = index[i];
        float take = p.find(a)->cost, keep = p.find(p.label)->cost;
        for (int j : {i - w, i + w, i % w ? i - 1 : i + w - 1, (i + 1) % w ? i + 1 : i - w + 1}) {
            if (j < 0 || j >= w * h || grid[j].label < 0) continue;
            int v = index[j];
            if (v >= 0 && v <= u) continue;
            const auto& q = grid[j];
            auto cost = [&](int x, int y) {
                if (x == y) return 0.f;
                auto px = p.find(x), py = p.find(y), qx = q.find(x), qy = q.find(y);
                if (!px || !py || !qx || !qy) return 605.f;
                V d = px->color - py->color, e = qx->color - qy->color;
                return float(14 + .75 * (std::min(130., norm(d)) + std::min(130., norm(e))) +
                             1.35 * std::min(100., norm(d - e)));
            };
            float kk = cost(p.label, q.label), tk = cost(a, q.label);
            if (v < 0) {
                keep += kk;
                take += tk;
            } else {
                // Binary energy (keep,keep)=kk, (take,take)=0. Truncated
                // distances obey the triangle inequality, so edge >= 0.
                float kt = cost(p.label, a);
                float edge = std::max(0.f, (tk + kt - kk) * .5f);
                keep += kt - edge;
                graph.addTermWeights(v, tk - edge, 0);
                graph.addEdges(u, v, edge, edge);
                connected = true;
            }
        }
        graph.addTermWeights(u, keep, take);
    }
    if (connected) graph.maxFlow();
    for (int i : visible) {
        if (connected && graph.inSourceSegment(index[i])) grid[i].label = a;
        index[i] = -1;
    }
}

struct Cut {
    vector<int> labels;
    vector<V> bias;
};

// Solve for a smooth correction on each side of the cut. Only gradients
// across a seam are changed. Compare both cameras at the SAME positions,
// so an edge that really exists in the scene keeps its contrast.
static Cut levelSeams(const vector<Pixel>& grid, vector<int> labels, int w, int h) {
    vector<V> bias(w * h), source(w * h);
    auto join = [&](int i, int j) {
        int a = labels[i], b = labels[j];
        if (a == b || a < 0 || b < 0) return;
        auto p = grid[i].find(b), q = grid[j].find(a);
        if (!p || !q) return;
        V offset = (p->color - grid[i].find(a)->color + grid[j].find(b)->color - q->color) * .5f;
        float mag = std::sqrt(offset.dot(offset));
        offset *= std::min(1.f, 68 / std::max(mag, 1.f));
        source[i] += offset;
        source[j] -= offset;
    };
    for (int i = 0; i < w * h; i++) {
        join(i, i % w == w - 1 ? i - w + 1 : i + 1);
        if (i >= w) join(i, i - w);
    }
    for (int round = 0; round < 22; round++)
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                V sum = source[i] + bias[x ? i - 1 : i + w - 1] + bias[x == w - 1 ? i - w + 1 : i + 1];
                if (y) sum += bias[i - w];
                if (y < h - 1) sum += bias[i + w];
                float denom = (y == 0 || y == h - 1) ? 3.018f : 4.018f;
                bias[i] += (sum / denom - bias[i]) * 1.55f;
            }
        }
    return {std::move(labels), std::move(bias)};
}

// Look for clusters of conflicting samples on the actual cut, not isolated
// mismatches elsewhere in an overlap. World rays wrap through +/-180° and
// let us discount the oversampled poles of the equirectangular image.
static vector<P> weakSeams(const vector<Pixel>& grid, const Sphere& sphere,
                           const vector<Camera>& cams) {
    struct Conflict {
        V ray;
        float weight;
    };
    vector<Conflict> conflicts;
    int w = sphere.w;
    for (int i = 0; i < int(grid.size()); i++) {
        const auto& p = grid[i];
        if (p.label < 0) continue;
        float worst = 0;
        for (int j : {i - w, i % w ? i - 1 : i + w - 1}) {
            if (j < 0) continue;
            const auto& q = grid[j];
            if (p.label == q.label || q.label < 0) continue;
            auto b = p.find(q.label), a = q.find(p.label);
            if (!a || !b) {
                // At the coverage boundary, missing overlap alone is not a visible defect.
                V jump = p.find(p.label)->color - q.find(q.label)->color;
                worst = std::max(worst, float(.65 * norm(jump)));
                continue;
            }
            V d = p.find(p.label)->color - b->color;
            V e = a->color - q.find(q.label)->color;
            // A colour offset alone is often exposure drift. Prioritise
            // discontinuities in edge strength across the two source views.
            float mismatch = .5f * (norm(d) + norm(e));
            float gradient = norm(d - e);
            worst = std::max(worst, .55f * mismatch + .85f * std::min(110.f, gradient));
        }
        if (worst > 36)
            conflicts.push_back({sphere.ray(i % w, i / w),
                                 clamp((worst - 36) / 34, 0, 1) * std::max(.25f, sphere.cy[i / w])});
    }
    // A fixed bank of spherical bins keeps the worst case linear in seam length.
    vector<P> result;
    for (int pass = 0; pass < 6; pass++) {
        float best = 10.f * w / 820;
        V aim{};
        for (int lat = -80; lat <= 80; lat += 8) {
            float z = std::sin(lat * pi / 180), r = std::cos(lat * pi / 180);
            int steps = cvRound(45 * r);
            for (int k = 0; k < steps; k++) {
                float angle = k * 2 * pi / steps;
                V axis(r * std::sin(angle), r * std::cos(angle), z);
                float support = 0;
                V sum{};
                for (auto& c : conflicts) {
                    float weight = c.weight * clamp((axis.dot(c.ray) - .966f) / .023f, 0, 1);
                    support += weight;
                    sum += c.ray * weight;
                }
                if (support <= best) continue;
                V target = unit(sum);
                bool covered = false;
                for (auto& cam : cams)
                    if (cam.axis().dot(target) > .985f) covered = true;
                if (!covered) {
                    best = support;
                    aim = target;
                }
            }
        }
        if (aim.dot(aim) < .5f) break;
        result.emplace_back(std::atan2(aim[0], aim[1]) * 180 / pi,
                            -std::asin(clamp(aim[2], -1, 1)) * 180 / pi);
        for (auto& c : conflicts)
            if (aim.dot(c.ray) > .91f) c.weight = 0;
    }
    return result;
}

static void penalizeNadirOcclusions(vector<Pixel>& grid, int w, int h) {
    // Occlusions by the photographer move between downward shots.
    // Penalise deep, local shadows only close to the nadir, and only
    // when at least two other views independently see brighter detail.
    for (int y = int(.86f * h); y < h; y++)
        for (int x = 0; x < w; x++) {
            auto& px = grid[y * w + x];
            if (px.samples.size() < 3) continue;
            float f = clamp((float(y) / h - .86f) / .08f, 0, 1);
            auto light = [](const Sample& s) {
                return (s.color[0] + 2 * s.color[1] + s.color[2]) * .25f;
            };
            float peak = 0, next = 0;
            for (auto& s : px.samples) {
                float v = light(s);
                if (v > peak) {
                    next = peak;
                    peak = v;
                } else
                    next = std::max(next, v);
            }
            float low = 1e9;
            for (auto& s : px.samples) {
                // Where views share a shadow, a single bright reflection
                // should not overrule them. Increase the penalty only when
                // two other views independently corroborate the difference.
                s.cost += clamp((next - light(s) - 15) / 26, 0, 1) * f * 440;
                if (s.cost < low) {
                    low = s.cost;
                    px.label = s.id;
                }
            }
        }
}

static Cut seams(vector<Camera>& cams, const Sphere& sphere, const Progress& progress,
                 vector<P>& repairs) {
    int w = sphere.w, h = sphere.h;
    vector<Pixel> grid(w * h);
    vector<vector<int>> visible(cams.size());
    parallel_for_(
        Range(0, h),
        [&](const Range& rows) {
            for (int y = rows.start; y < rows.end; y++)
                for (int x = 0; x < w; x++) {
                    V ray = sphere.ray(x, y);
                    int i = y * w + x;
                    auto& px = grid[i];
                    float best = 1e9;
                    for (int id = 0; id < int(cams.size()); id++) {
                        auto& c = cams[id];
                        if (c.axis().dot(ray) < .4f) continue;
                        P src = c.project(ray);
                        if (src.x < -c.image.cols * .28f || src.y < -c.image.rows * .28f ||
                            src.x > c.image.cols * 1.28f || src.y > c.image.rows * 1.28f)
                            continue;
                        src = c.corrected(src);
                        if (!c.inside(src, 1)) continue;
                        float dx = 2 * src.x / c.image.cols - 1, dy = 2 * src.y / c.image.rows - 1;
                        float edge = std::max(std::abs(dx), std::abs(dy));
                        float cost = .60f * (dx * dx + dy * dy) + 240 * std::max(0.f, edge - .925f);
                        px.samples.push_back({id, src, c.color(src), cost});

                        if (cost < best) {
                            best = cost;
                            px.label = id;
                        }
                    }
                }
        },
        16);
    for (int i = 0; i < w * h; i++)
        for (const auto& sample : grid[i].samples) visible[sample.id].push_back(i);
    illuminate(cams, grid);
    penalizeNadirOcclusions(grid, w, h);
    vector<int> index(w * h, -1);

    for (int pass = 0; pass < 3; pass++) {
        for (int j = 0; j < int(cams.size()); j++) {
            int id = pass % 2 ? int(cams.size()) - 1 - j : j;
            expand(grid, visible[id], id, w, h, index);
            progress(1, (pass * int(cams.size()) + j + 1) / 3);
        }
    }
    for (int i = 0; i < w * h; i++) index[i] = grid[i].label;
    repairs = weakSeams(grid, sphere, cams);
    return levelSeams(grid, std::move(index), w, h);
}

static float render(const vector<Camera>& cams, const Cut& cut, int w, int h, Mat& out, float center,
                    const Progress& progress) {
    const auto& labels = cut.labels;
    Sphere sphere(out.cols, out.rows, center);
    vector<int> missing(out.rows);
    for (int start = 0; start < out.rows; start += 256) {
        progress(2, start);
        parallel_for_(
            Range(start, std::min(start + 256, out.rows)),
            [&](const Range& range) {
                for (int y = range.start; y < range.end; y++) {
                    float gy = clamp((y + .5f) * h / out.rows - .5f, 0, h - 1.001f);
                    int top = int(gy) * w;
                    float v = gy - int(gy);
                    for (int x = 0; x < out.cols; x++) {
                        V ray = sphere.ray(x, y);
                        float gx = (x + .5f) * w / out.cols - .5f;
                        int left = int(std::floor(gx));
                        float u = gx - left;
                        int l = (left + w) % w, r = (left + 1) % w;
                        int ids[] = {labels[top + l], labels[top + r], labels[top + w + l],
                                     labels[top + w + r]};
                        float weights[] = {(1 - u) * (1 - v), u * (1 - v), (1 - u) * v, u * v};
                        V result{};
                        float total = 0, dominant = 0;
                        V primary{};
                        auto sample = [&](int id, float weight) {
                            if (id < 0 || weight <= 0) return;
                            const auto& c = cams[id];
                            P src = c.project(ray);
                            src = c.corrected(src);
                            if (!c.inside(src)) return;
                            V color = c.color(src) + c.cell(src).get(c.light);
                            if (weight > dominant) {
                                dominant = weight;
                                primary = color;
                            }
                            result += color * weight;
                            total += weight;
                        };
                        if (ids[0] == ids[1] && ids[0] == ids[2] && ids[0] == ids[3])
                            sample(ids[0], 1);
                        else {
                            // Sum the support of each camera before sampling. Blend
                            // agreeing detail, narrow the transition around ghosts.
                            float votes[4]{};
                            for (int k = 0; k < 4; k++) {
                                int j = 0;
                                while (ids[j] != ids[k]) j++;
                                votes[j] += weights[k];
                            }
                            for (int k = 0; k < 4; k++) sample(ids[k], votes[k]);
                        }
                        if (!total)
                            for (int id = 0; id < int(cams.size()) && !total; id++) sample(id, 1);
                        // A local correction can uncover a hairline gap. Extend
                        // the nearest valid border only within 1% of its short side.
                        if (!total) {
                            float nearest = .01f;
                            for (const auto& c : cams) {
                                if (c.axis().dot(ray) < .4f) continue;
                                P q = c.corrected(c.project(ray));
                                P edge(clamp(q.x, 0, c.image.cols - 2),
                                       clamp(q.y, 0, c.image.rows - 2));
                                float dist =
                                    float(norm(q - edge)) / std::min(c.image.cols, c.image.rows);
                                if (dist >= nearest) continue;
                                nearest = dist;
                                result = c.color(edge) + c.cell(edge).get(c.light);
                                total = dominant = 1;
                            }
                        }
                        if (total > 0) {
                            result *= 1 / total;
                            if (dominant < total) {
                                V diff = primary - result;
                                float disagreement =
                                    std::sqrt(diff.dot(diff)) * total / (total - dominant);
                                result += diff * (clamp((disagreement - 16) / 65, 0, 1) *
                                                  clamp((dominant / total - .5f) * 8, 0, 1));
                            }
                            result += (cut.bias[top + l] * weights[0] + cut.bias[top + r] * weights[1] +
                                       cut.bias[top + w + l] * weights[2] +
                                       cut.bias[top + w + r] * weights[3]);
                        } else
                            missing[y]++;
                        out.at<Vec3b>(y, x) = result;
                    }
                }
            },
            12);
    }
    int total = 0;
    for (int n : missing) total += n;
    return 1 - float(total) / out.total();
}

struct Stats {
    vector<P> repairs;
    int pairs = 0, supported = 0, tracks = 0;
    float before = 0, after = 0, coverage = 0;
};
// The nominal pivot is a prior. Estimate a common lever arm / scene depth
// from consistent horizontal disparities, with one vote per camera pair.
static float estimatePivot(const vector<Camera>& cams, const vector<Track>& tracks) {
    float prior = cams.front().pivot;
    vector<float> votes;
    for (size_t begin = 0; begin < tracks.size();) {
        int i = tracks[begin].a.id, j = tracks[begin].b.id;
        float baseline = norm(cams[i].axis() - cams[j].axis());
        vector<float> ratios;
        while (begin < tracks.size() && tracks[begin].a.id == i && tracks[begin].b.id == j) {
            const auto& d = tracks[begin++].delta;
            if (std::abs(d.y) < 14) ratios.push_back(d.x / (baseline * focal));
        }
        if (ratios.size() < 8) continue;
        std::sort(ratios.begin(), ratios.end());
        if (ratios[ratios.size() * 3 / 4] - ratios[ratios.size() / 4] < .09f)
            votes.push_back(ratios[ratios.size() / 2]);
    }
    if (votes.size() < 5 || prior == 0) return prior;
    // An indoor sweep often alternates close and distant walls. Limit the
    // influence of each vote without letting the far half erase near depth.
    float total = 0;
    for (float vote : votes) total += clamp(prior + vote, 0, .18f);
    return clamp(total / votes.size(), 0, .145f);
}

static void prepareGray(Camera& c) {
    cvtColor(c.image, c.gray, COLOR_RGB2GRAY);
    // Low-pass before tangent-plane decimation to avoid matching aliases.
    if (c.fx > focal * 2)
        GaussianBlur(c.gray, c.gray, Size(5, 5), std::min(1.6f, .32f * c.fx / focal));
}

static Stats stitch(vector<Camera>& cams, Mat& out, float center, const Progress& progress) {
    Stats stats;
    vector<Track> tracks;
    for (auto& c : cams) {
        CV_Assert(checkRange(Mat(c.worldToCamera)) && c.fx > 0 && c.fy > 0 &&
                  std::abs(c.axis().dot(c.axis()) - 1) < .01f);
        prepareGray(c);
    }
    // Estimate parallax on the level ring first. Insufficient votes retain
    // the configured pivot. The sky and ground are poor distance anchors.
    if (cams.front().pivot > 0) {
        vector<Track> probes;
        vector<std::pair<int, int>> ring;
        for (int i = 0; i < int(cams.size()); i++) {
            if (std::abs(cams[i].axis()[2]) > .25f) continue;
            for (int j = i + 1; j < int(cams.size()); j++) {
                if (std::abs(cams[j].axis()[2]) > .25f) continue;
                float cosine = cams[i].axis().dot(cams[j].axis());
                if (cosine < .72f || cosine > .98f) continue;
                ring.emplace_back(i, j);
            }
        }
        vector<vector<Track>> estimates(ring.size());
        parallel_for_(Range(0, int(ring.size())), [&](const Range& range) {
            for (int k = range.start; k < range.end; k++) {
                auto [i, j] = ring[k];
                vector<std::pair<P, P>> pairs;
                match(cams, i, j, estimates[k], &pairs);
            }
        });
        progress(0, 0);
        for (const auto& edge : estimates) probes.insert(probes.end(), edge.begin(), edge.end());
        float pivot = estimatePivot(cams, probes);

        for (auto& c : cams) c.pivot = pivot;
    }
    // Keep JNI callbacks on the calling thread. Parallel workers own their
    // output independently and merge in capture order for deterministic fits.
    vector<std::pair<int, int>> candidates;
    for (int i = 0; i < int(cams.size()); i++) {
        for (int j = i + 1; j < int(cams.size()); j++) {
            float cosine = cams[i].axis().dot(cams[j].axis());
            if (cosine >= .49f && cosine <= .998f) candidates.emplace_back(i, j);
        }
    }
    vector<Features> features(cams.size());
    // Overlap expensive feature pyramids with independent patch searches.
    // Two pyramids at most can be resident, even on many-core devices.
    vector<int> featureViews;
    for (int i = 0; i < int(cams.size()); i++)
        if (cams[i].axis()[2] < .25) featureViews.push_back(i);
    stats.pairs = int(candidates.size());
    const int batch = std::clamp(getNumThreads(), 2, 8) * 2;
    vector<vector<Track>> patches(stats.pairs), scaleMatches(stats.pairs);
    int detected = 0;
    for (int start = 0; start < stats.pairs || detected < int(featureViews.size());) {
        int size = std::min(batch, stats.pairs - start);
        int count = std::min(2, int(featureViews.size()) - detected);
        parallel_for_(Range(0, size + count), [&](const Range& range) {
            for (int k = range.start; k < range.end; k++) {
                if (k < count) {
                    int i = featureViews[detected + k];
                    features[i].detect(cams[i]);
                } else {
                    int edge = start + k - count;
                    auto [i, j] = candidates[edge];
                    match(cams, i, j, patches[edge]);
                }
            }
        });
        detected += count;
        start += size;
        progress(0, start * int(cams.size()) * 2 / (3 * std::max(1, stats.pairs)));
    }
    parallel_for_(Range(0, stats.pairs), [&](const Range& range) {
        for (int k = range.start; k < range.end; k++) {
            auto [i, j] = candidates[k];
            if (!features[i].keys.empty() && !features[j].keys.empty())
                anchors(cams, features, i, j, scaleMatches[k]);
        }
    });
    for (int k = 0; k < stats.pairs; k++) {
        if (!scaleMatches[k].empty() || !patches[k].empty()) stats.supported++;
        tracks.insert(tracks.end(), scaleMatches[k].begin(), scaleMatches[k].end());
        tracks.insert(tracks.end(), patches[k].begin(), patches[k].end());
    }
    patches.clear();
    scaleMatches.clear();
    features.clear();
    fit(cams, tracks);
    stats.tracks = int(tracks.size());
    vector<P> offsets;
    for (auto& c : cams) offsets.insert(offsets.end(), c.warp, c.warp + N);
    for (auto& t : tracks) {
        stats.before += float(norm(t.delta)) / tracks.size();
        stats.after += float(norm(t.residual(offsets))) / tracks.size();
    }
    vector<Track> fine;
    for (int start = 0; start < stats.pairs; start += batch) {
        int size = std::min(batch, stats.pairs - start);
        vector<vector<Track>> perPair(size);
        parallel_for_(Range(0, size), [&](const Range& r) {
            for (int k = r.start; k < r.end; k++) {
                auto [i, j] = candidates[start + k];
                if (cams[i].axis().dot(cams[j].axis()) > .62) refineEdges(cams, i, j, perPair[k]);
            }
        });
        for (auto& row : perPair)
            if (row.size() >= 4) fine.insert(fine.end(), row.begin(), row.end());
        progress(0, (2 * stats.pairs + start + size) * int(cams.size()) / (3 * stats.pairs));
    }
    // Only compare adjacent lower rings. Index each worker's output by
    // pair so reductions and seam locations stay deterministic.
    vector<std::pair<int, int>> below;
    for (auto [i, j] : candidates) {
        if (cams[i].axis()[2] < cams[j].axis()[2]) std::swap(i, j);
        if (cams[i].axis()[2] < -.35 && cams[j].axis()[2] < -.9 &&
            cams[i].axis().dot(cams[j].axis()) > .62)
            below.emplace_back(i, j);
    }
    vector<vector<Track>> edges(below.size());
    auto collect = [&](bool initial) {
        parallel_for_(Range(0, int(below.size())), [&](const Range& range) {
            for (int k = range.start; k < range.end; k++) {
                auto [i, j] = below[k];
                edges[k].clear();
                if (initial) {
                    if (cams[i].axis()[2] > -.9) stitchBorders(cams, i, j, edges[k]);
                } else
                    refineEdges(cams, i, j, edges[k]);
            }
        });
        for (auto& row : edges)
            if (row.size() >= 4) fine.insert(fine.end(), row.begin(), row.end());
    };
    auto support = fine.size();
    collect(true);
    bool bridge = fine.size() > support;
    for (int pass = 0; pass < (bridge ? 3 : 1); pass++) {
        if (pass) {
            progress(0, int(cams.size()));
            fine.clear();
            collect(false);
            if (fine.empty()) break;
            offsets.clear();
            for (auto& c : cams) offsets.insert(offsets.end(), c.warp, c.warp + N);
        }
        fit(cams, fine);
        for (int k = 0; k < int(offsets.size()); k++) {
            auto& c = cams[k / N];
            P& d = c.warp[k % N];
            float limit = pass ? .053f : (bridge && c.axis()[2] < -.35 ? .19f : .06f);
            float step = std::min(c.image.cols, c.image.rows) * limit;
            d = offsets[k] + d * std::min(.95f, step / std::max(float(norm(d)), 1.f));
        }
    }
    for (auto& c : cams) c.gray.release();
    Sphere coarse(std::min(out.cols / 5, 820), std::min(out.rows / 5, 410), center);
    auto labels = seams(cams, coarse, progress, stats.repairs);
    stats.coverage = render(cams, labels, coarse.w, coarse.h, out, center, progress);
    return stats;
}
}  // namespace sphere

#ifdef __ANDROID__
#include <jni.h>
#include <android/log.h>

namespace {
using namespace sphere;
struct Cancelled {};
void fail(JNIEnv* env, const char* message) {
    if (!env->ExceptionCheck())
        env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), message);
}
}  // namespace

extern "C" JNIEXPORT void JNICALL Java_com_n30dyn4m1c_photosphere_stitching_NativeSphere_prepare(
    JNIEnv* env, jobject, jlong address, jfloat hfov) {
    try {
        Camera c{};
        c.image = *reinterpret_cast<Mat*>(address);
        c.fx = c.image.cols / (2 * std::tan(hfov * CV_PI / 360));
        prepareGray(c);
        Features features;
        features.detect(c, true);
    } catch (const std::exception& e) {
        fail(env, e.what());
    }
}

extern "C" JNIEXPORT void JNICALL Java_com_n30dyn4m1c_photosphere_stitching_NativeSphere_clearPrepared(
    JNIEnv*, jobject) {
    clearPrepared();
}

extern "C" JNIEXPORT jfloat JNICALL Java_com_n30dyn4m1c_photosphere_stitching_NativeSphere_render(
    JNIEnv* env, jobject, jlongArray addresses, jdoubleArray geometry, jlong output, jfloat center,
    jfloat pivot, jobject callback, jfloatArray repairs) {
    try {
        int count = env->GetArrayLength(addresses);
        CV_Assert(count >= 2 && count <= 128 && env->GetArrayLength(geometry) == count * 11);
        vector<jlong> pointers(count);
        vector<double> data(count * 11);
        env->GetLongArrayRegion(addresses, 0, count, pointers.data());
        env->GetDoubleArrayRegion(geometry, 0, count * 11, data.data());
        if (env->ExceptionCheck()) return 0;
        vector<Camera> cams(count);
        for (int i = 0; i < count; i++) {
            Camera& c = cams[i];
            c.image = *reinterpret_cast<Mat*>(pointers[i]);
            CV_Assert(c.image.type() == CV_8UC3 && !c.image.empty());
            for (int j = 0; j < 9; j++) c.worldToCamera(j % 3, j / 3) = float(data[i * 11 + j]);
            c.fx = float(data[i * 11 + 9]);
            c.fy = float(data[i * 11 + 10]);
            c.pivot = pivot;
        }
        auto report = env->GetMethodID(env->GetObjectClass(callback), "update", "(II)V");
        if (!report) return 0;
        auto& dst = *reinterpret_cast<Mat*>(output);
        CV_Assert(dst.type() == CV_8UC3 && dst.cols >= 256 && dst.cols <= 8192 &&
                  dst.rows == dst.cols / 2);
        Stats s = stitch(cams, dst, center * pi / 180, [&](int stage, int done) {
            env->CallVoidMethod(callback, report, stage, done);
            if (env->ExceptionCheck()) throw Cancelled{};
        });
        CV_Assert(env->GetArrayLength(repairs) == 12);
        for (size_t i = 0; i < s.repairs.size(); i++) {
            jfloat angles[] = {s.repairs[i].x, s.repairs[i].y};
            env->SetFloatArrayRegion(repairs, 2 * i, 2, angles);
        }
        __android_log_print(ANDROID_LOG_INFO, "PhotoSphere",
                            "Native sphere: %d/%d pairs, %d tracks; mean tangent residual %.2f -> %.2f "
                            "px; coverage %.5f",
                            s.supported, s.pairs, s.tracks, s.before, s.after, s.coverage);
        return s.coverage;
    } catch (const Cancelled&) {
        return 0;
    } catch (const std::exception& e) {
        fail(env, e.what());
        return 0;
    }
}

extern "C" JNIEXPORT jfloatArray JNICALL Java_com_n30dyn4m1c_photosphere_stitching_NativeSphere_compare(
    JNIEnv* env, jobject, jlong previous, jlong current, jfloatArray poses, jfloat hfov, jfloat vfov) {
    try {
        float data[18];
        CV_Assert(env->GetArrayLength(poses) == 18);
        env->GetFloatArrayRegion(poses, 0, 18, data);
        if (env->ExceptionCheck()) return nullptr;
        vector<Camera> cams(2);
        for (int i = 0; i < 2; i++) {
            auto& c = cams[i];
            c.gray = c.image = *reinterpret_cast<Mat*>(i ? current : previous);
            CV_Assert(c.gray.type() == CV_8U && !c.gray.empty());
            for (int j = 0; j < 9; j++) c.worldToCamera(j % 3, j / 3) = data[i * 9 + j];
            c.fx = .5f * c.image.cols / std::tan(hfov * pi / 360);
            c.fy = .5f * c.image.rows / std::tan(vfov * pi / 360);
            c.pivot = 0;
        }
        Vec4f result = guidance(cams);
        if (result[3] == 0) return nullptr;
        auto out = env->NewFloatArray(4);
        if (out) env->SetFloatArrayRegion(out, 0, 4, result.val);
        return out;
    } catch (const std::exception& e) {
        fail(env, e.what());
        return nullptr;
    }
}
#endif
