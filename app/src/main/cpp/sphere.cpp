#include <opencv2/core.hpp>
#include <opencv2/imgproc.hpp>
#include <opencv2/imgproc/detail/gcgraph.hpp>
#include <algorithm>
#include <array>
#include <cmath>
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

static Mat patch(const Camera& c, const Plane& plane, Mat& mask) {
    Mat map(420, 360, CV_32FC2);
    mask.create(map.size(), CV_8U);
    for (int y = 0; y < map.rows; y++)
        for (int x = 0; x < map.cols; x++) {
            P p = c.project(plane.ray(P(x, y)));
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

// Corners alone miss cornices, door jambs and featureless cabinet edges.
// For a long straight edge constrain just the normal, not its tangent.
static void lines(const Mat& a, const Mat& b, const Mat& ma, const Mat& mb, const vector<Camera>& cams,
                  const Plane& plane, int i, int j, vector<Track>& tracks) {
    vector<Vec4f> first, second;
    auto detect = createLineSegmentDetector(LSD_REFINE_NONE);
    detect->detect(a, first);
    detect->detect(b, second);
    for (Vec4f f : first) {
        P p(f[0], f[1]), q(f[2], f[3]);
        float len = norm(q - p);
        if (len < 18 || !ma.at<uchar>((p + q) * .5f)) continue;
        P t = (q - p) * (1.f / len), n(-t.y, t.x);
        float best = 18, next = 18;
        P u, v;
        for (Vec4f g : second) {
            P r(g[0], g[1]), s(g[2], g[3]);
            float l = norm(s - r);
            if (l < 18 || !mb.at<uchar>((r + s) * .5f) || t.dot(s - r) < .982f * l) continue;
            float start = std::max(0.f, (r - p).dot(t)), end = std::min(len, (s - p).dot(t));
            if (end - start < 14) continue;
            float distance =
                std::abs(((r - p) + (s - q)).dot(n) * .5f) + std::abs((s - r).dot(n)) * 18 / l;
            if (distance < best) {
                next = best;
                best = distance;
                u = r;
                v = s;
            } else
                next = std::min(next, distance);
        }
        // Repeated tiles and cabinet trim are common: require a clear winner
        // and a short normal correction before letting a line bend the mesh.
        if (best > 14 || best > next * .75f) continue;
        float start = std::max(0.f, (u - p).dot(t)), end = std::min(len, (v - p).dot(t));
        for (float k = start + 4; k < end - 3; k += 7) {
            P x = p + t * k;
            P y = u + (v - u) * ((x - u).dot(t) / (v - u).dot(t));
            if (!ma.at<uchar>(x) || !mb.at<uchar>(y)) continue;
            Side left(i, cams[i], plane, x), right(j, cams[j], plane, y);
            Matx22f proj(n.x * n.x, n.x * n.y, n.y * n.x, n.y * n.y);
            left.inverse = proj * left.inverse;
            right.inverse = proj * right.inverse;
            tracks.push_back({left, right, x - y, 1.3f, 1});
        }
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
    if (!pairs) lines(left, right, ma, mb, cams, plane, i, j, tracks);
    vector<P> keys;
    goodFeaturesToTrack(left, keys, 125, 0.001, 9, common, 5);
    vector<Track> candidates;
    vector<P> locations;
    for (P p : keys) {
        constexpr int rad = 8, search = 55;
        int x = int(p.x), y = int(p.y);
        if (x < rad || y < rad || x >= left.cols - rad || y >= left.rows - rad) continue;
        Rect tpl(x - rad, y - rad, 2 * rad + 1, 2 * rad + 1);
        Rect region =
            (tpl + Size(2 * search, 2 * search) - Point(search, search)) & Rect(Point(), right.size());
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
        if (1 - best > .88 * (1 - second)) continue;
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
            if (d.dot(d) < 19) support++;
        }
        if (support >= 4) {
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
    auto apply = [&](const vector<P>& v, vector<P>& out) {
        for (int i = 0; i < count; i++) out[i] = v[i] * .00015f;
        auto spring = [&](int i, int j) {
            P d = (v[i] - v[j]) * .075f;
            out[i] += d;
            out[j] -= d;
        };
        for (int i = 0; i < count; i++) {
            if (i % NX) spring(i, i - 1);
            if (i % N >= NX) spring(i, i - NX);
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
        float limit = .14f * std::min(cam.image.cols, cam.image.rows);
        cam.warp[i % N] = x[i] * std::min(1.f, limit / std::max(1.f, float(norm(x[i]))));
    }
}

struct Sphere {
    int w, h;
    vector<float> sx, cx;
    Sphere(int width, int height, float center) : w(width), h(height), sx(w), cx(w) {
        for (int x = 0; x < w; x++) {
            float a = center + ((x + .5f) / w - .5f) * (2 * pi);
            sx[x] = std::sin(a);
            cx[x] = std::cos(a);
        }
    }
    V ray(int x, int y) const {
        float a = (.5f - (y + .5f) / h) * pi;
        float c = std::cos(a);
        return V(sx[x] * c, cx[x] * c, std::sin(a));
    }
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
    float diff(int i, int j) const {
        auto a = find(i), b = find(j);
        if (!a || !b) return 600;
        V d = a->color - b->color;
        return std::min(90.f, std::sqrt(d.dot(d)));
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

// A seam crossing a long edge can get stuck when only one side may grow.
// Reconsider both labels together on their overlap, holding other views fixed.
static void swapCut(vector<Pixel>& grid, const vector<int>& visible, int a, int b, int w, int h,
                    vector<int>& index) {
    vector<int> nodes;
    for (int i : visible) {
        const auto& p = grid[i];
        if ((p.label == a || p.label == b) && p.find(b)) {
            index[i] = int(nodes.size());
            nodes.push_back(i);
        }
    }
    if (nodes.empty()) return;
    detail::GCGraph<float> graph(nodes.size(), 4 * nodes.size() + 2);
    bool connected = false;
    for (size_t u = 0; u < nodes.size(); u++) graph.addVtx();
    for (int i : nodes) {
        const auto& p = grid[i];
        int u = index[i];
        float ca = p.find(a)->cost, cb = p.find(b)->cost;
        for (int j :
             {i - w, i + w, i % w == 0 ? i + w - 1 : i - 1, i % w == w - 1 ? i - w + 1 : i + 1}) {
            if (j < 0 || j >= w * h || grid[j].label < 0) continue;
            int v = index[j];
            if (v >= 0 && v <= u) continue;
            const auto& q = grid[j];
            auto cost = [&](int a, int b) { return a == b ? 0.f : 5.f + p.diff(a, b) + q.diff(a, b); };
            if (v < 0) {
                ca += cost(a, q.label);
                cb += cost(b, q.label);
            } else {
                float edge = cost(a, b);
                graph.addEdges(u, v, edge, edge);
                connected = true;
            }
        }
        graph.addTermWeights(u, cb, ca);
    }
    if (connected) graph.maxFlow();
    for (int i : nodes) {
        if (connected) grid[i].label = graph.inSourceSegment(index[i]) ? a : b;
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

static Cut seams(vector<Camera>& cams, const Sphere& sphere, const Progress& progress) {
    int w = sphere.w, h = sphere.h;
    vector<Pixel> grid(w * h);
    vector<vector<int>> visible(cams.size());
    for (int y = 0; y < h; y++)
        for (int x = 0; x < w; x++) {
            V ray = sphere.ray(x, y);
            int i = y * w + x;
            auto& px = grid[i];
            float best = 1e9;
            for (int id = 0; id < int(cams.size()); id++) {
                auto& c = cams[id];
                if (c.axis().dot(ray) < .4f) continue;
                P src = c.project(ray);
                if (src.x < -c.image.cols * .15f || src.y < -c.image.rows * .15f ||
                    src.x > c.image.cols * 1.15f || src.y > c.image.rows * 1.15f)
                    continue;
                src += c.cell(src).get(c.warp);
                if (!c.inside(src, 1)) continue;
                float dx = 2 * src.x / c.image.cols - 1, dy = 2 * src.y / c.image.rows - 1;
                float edge = std::max(std::abs(dx), std::abs(dy));
                float cost = 1.6f * (dx * dx + dy * dy) + 450 * std::max(0.f, edge - .87f);
                px.samples.push_back({id, src, c.color(src), cost});
                visible[id].push_back(i);
                if (cost < best) {
                    best = cost;
                    px.label = id;
                }
            }
        }
    illuminate(cams, grid);
    vector<int> index(w * h, -1);

    for (int j = 0; j < int(cams.size()); j++) {
        vector<bool> seen(cams.size());
        for (int i : visible[j])
            for (const auto& sample : grid[i].samples) seen[sample.id] = true;
        for (int b = j + 1; b < int(cams.size()); b++)
            if (seen[b]) swapCut(grid, visible[j], j, b, w, h, index);
        progress(1, j + 1);
    }
    for (int i = 0; i < w * h; i++) index[i] = grid[i].label;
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
                        float total = 0;
                        auto sample = [&](int id, float weight) {
                            if (id < 0 || weight <= 0) return;
                            const auto& c = cams[id];
                            P src = c.project(ray);
                            src += c.cell(src).get(c.warp);
                            if (!c.inside(src)) return;
                            result += (c.color(src) + c.cell(src).get(c.light)) * weight;
                            total += weight;
                        };
                        if (ids[0] == ids[1] && ids[0] == ids[2] && ids[0] == ids[3])
                            sample(ids[0], 1);
                        else
                            for (int k = 0; k < 4; k++) sample(ids[k], weights[k]);
                        if (!total)
                            for (int id = 0; id < int(cams.size()) && !total; id++) sample(id, 1);
                        if (total > 0) {
                            result *= 1 / total;
                            result += (cut.bias[top + l] * weights[0] + cut.bias[top + r] * weights[1] +
                                       cut.bias[top + w + l] * weights[2] +
                                       cut.bias[top + w + r] * weights[3]);
                        } else
                            missing[y]++;
                        out.at<Vec3b>(y, x) = result;
                    }
                }
            },
            3);
    }
    int total = 0;
    for (int n : missing) total += n;
    return 1 - float(total) / out.total();
}

struct Stats {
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
    std::sort(votes.begin(), votes.end());
    return clamp(prior + votes[votes.size() / 2], 0, .145f);
}

static Stats stitch(vector<Camera>& cams, Mat& out, float center, const Progress& progress) {
    Stats stats;
    vector<Track> tracks;
    for (auto& c : cams) {
        CV_Assert(checkRange(Mat(c.worldToCamera)) && c.fx > 0 && c.fy > 0 &&
                  std::abs(c.axis().dot(c.axis()) - 1) < .01f);
        cvtColor(c.image, c.gray, COLOR_RGB2GRAY);
    }
    // Estimate parallax on the level ring first. Insufficient votes retain
    // the configured pivot. The sky and ground are poor distance anchors.
    if (cams.front().pivot > 0) {
        vector<Track> probes;
        for (int i = 0; i < int(cams.size()); i++) {
            if (std::abs(cams[i].axis()[2]) > .25f) continue;
            progress(0, 0);
            for (int j = i + 1; j < int(cams.size()); j++) {
                if (std::abs(cams[j].axis()[2]) > .25f) continue;
                float cosine = cams[i].axis().dot(cams[j].axis());
                if (cosine < .72f || cosine > .98f) continue;
                vector<std::pair<P, P>> pairs;
                match(cams, i, j, probes, &pairs);
            }
        }
        float pivot = estimatePivot(cams, probes);

        for (auto& c : cams) c.pivot = pivot;
    }
    // Keep JNI callbacks on the calling thread. Parallel workers own their
    // output independently and merge in capture order for deterministic fits.
    for (int i = 0; i < int(cams.size()); i++) {
        vector<int> candidates;
        for (int j = i + 1; j < int(cams.size()); j++) {
            float cosine = cams[i].axis().dot(cams[j].axis());
            if (cosine >= .49f && cosine <= .998f) candidates.push_back(j);
        }
        stats.pairs += int(candidates.size());
        vector<vector<Track>> edges(candidates.size());
        parallel_for_(
            Range(0, int(candidates.size())),
            [&](const Range& range) {
                for (int k = range.start; k < range.end; k++) match(cams, i, candidates[k], edges[k]);
            },
            3);
        for (const auto& edge : edges) {
            if (!edge.empty()) stats.supported++;
            tracks.insert(tracks.end(), edge.begin(), edge.end());
        }
        progress(0, i + 1);
    }
    for (auto& c : cams) c.gray.release();

    fit(cams, tracks);
    stats.tracks = int(tracks.size());
    vector<P> offsets;
    for (auto& c : cams) offsets.insert(offsets.end(), c.warp, c.warp + N);
    for (auto& t : tracks) {
        stats.before += float(norm(t.delta)) / tracks.size();
        stats.after += float(norm(t.residual(offsets))) / tracks.size();
    }
    Sphere coarse(out.cols / 5, out.rows / 5, center);
    auto labels = seams(cams, coarse, progress);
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

extern "C" JNIEXPORT jfloat JNICALL Java_com_n30dyn4m1c_photosphere_stitching_NativeSphere_render(
    JNIEnv* env, jobject, jlongArray addresses, jdoubleArray geometry, jlong output, jfloat center,
    jfloat pivot, jobject callback) {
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
