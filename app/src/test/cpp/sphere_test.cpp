// Host regression tests. Compile with the same OpenCV headers as sphere.cpp.
#include <opencv2/core/version.hpp>
#if CV_VERSION_MAJOR >= 5
#include <opencv2/features.hpp>
#endif
#include "../../main/cpp/sphere.cpp"
#include <iostream>

using namespace sphere;

// Two views of one textured plane with a known camera baseline. The scene
// uses the second camera's axes, so a rightward baseline shifts pixels left.
static Vec4f motion(float dx, float dy, float dz, bool flat = false, bool verifyMatch = false) {
    Mat texture(1100, 1500, CV_8U, Scalar(80));
    if (!flat) {
        RNG rng(35);
        rng.fill(texture, RNG::UNIFORM, 0, 255);
        GaussianBlur(texture, texture, Size(9, 9), 1.6);
    }
    vector<Camera> cams(2);
    for (int id = 0; id < 2; id++) {
        auto& c = cams[id];
        float theta = id ? 0.f : -.53f;
        float a = std::cos(theta), b = std::sin(theta);
        c.worldToCamera = R(a, 0, -b, 0, 1, 0, b, 0, a);
        c.fx = c.fy = 370;
        c.pivot = 0;
        Mat map(512, 384, CV_32FC2);
        for (int y = 0; y < map.rows; y++)
            for (int x = 0; x < map.cols; x++) {
                V ray = c.worldToCamera.t() * V((x - 192) / c.fx, (y - 256) / c.fy, 1);
                V world = ray * ((1 - id * dz) / ray[2]) + V(id * dx, id * dy, id * dz);
                map.at<P>(y, x) = P(910 + 360 * world[0], 550 + 360 * world[1]);
            }
        remap(texture, c.gray, map, noArray(), INTER_LINEAR, BORDER_REFLECT);
        c.image = c.gray;
    }
    if (verifyMatch) {
        // The stitch uses the reverse check and adaptive window, while the
        // live guide follows a faster path. Exercise both under exposure drift.
        cams[1].gray.convertTo(cams[1].gray, CV_8U, .75, 12);
        vector<Track> tracks;
        match(cams, 0, 1, tracks);
        CV_Assert(tracks.size() >= 10);
        fit(cams, tracks);
        vector<P> offsets;
        for (const auto& c : cams) offsets.insert(offsets.end(), c.warp, c.warp + N);
        double before = 0, after = 0;
        for (const auto& track : tracks) {
            before += norm(track.delta);
            after += norm(track.residual(offsets));
        }
        CV_Assert(after < .25 * before);
    }
    return guidance(cams);
}

int main() {
    {
        Camera cached{};
        cached.gray = Mat(256, 256, CV_8U);
        randu(cached.gray, Scalar(0), Scalar(255));
        cached.image = cached.gray;
        Features first, second, replaced;
        first.detect(cached, true);
        second.detect(cached);
        CV_Assert(!first.descriptors.empty() && first.descriptors.data == second.descriptors.data);
        cached.gray.setTo(0);
        replaced.detect(cached);
        CV_Assert(replaced.keys.empty());
        clearPrepared();
    }
    setNumThreads(2);
    for (V shift :
         {V(), V(.09, 0, 0), V(-.09, 0, 0), V(0, .09, 0), V(0, -.09, 0), V(0, 0, .1), V(0, 0, -.1)}) {
        Vec4f g = motion(shift[0], shift[1], shift[2]);
        std::cerr << shift << " => " << g << std::endl;
        CV_Assert(g[3] >= 8);
        CV_Assert(std::abs(g[0] + shift[0]) < .025 && std::abs(g[1] + shift[1]) < .025);
        CV_Assert(std::abs(g[2] - shift[2] / (1 - shift[2])) < .025);
    }
    CV_Assert(motion(0, 0, 0, true)[3] == 0);
    CV_Assert(motion(.07f, -.04f, 0, false, true)[3] >= 8);

    // A continuous high-disagreement seam at the longitude wrap should
    // suggest one direction, even when the panorama is centred elsewhere.
    Sphere sphereGrid(360, 180, pi / 2);
    vector<Pixel> grid(360 * 180);
    for (int y = 84; y <= 96; y++) {
        for (int x : {0, 359}) {
            Pixel& pixel = grid[y * 360 + x];
            pixel.label = x == 0 ? 0 : 1;
            pixel.samples = {{0, {}, V(), 0}, {1, {}, V(90, 90, 90), 0}};
        }
    }
    auto targets = weakSeams(grid, sphereGrid, {});
    CV_Assert(targets.size() == 1 && std::abs(targets[0].x + 90) < 1 &&
              std::abs(targets[0].y) < 1);
    for (auto& pixel : grid)
        if (pixel.label >= 0) pixel.samples[1].color = V(2, 2, 2);
    CV_Assert(weakSeams(grid, sphereGrid, {}).empty());

    // A single reflection is insufficient evidence to replace a dark floor.
    // Two brighter observations can exclude a passing shadow at the pole.
    vector<Pixel> floor(100);
    for (auto& pixel : floor) {
        pixel.label = 0;
        pixel.samples = {{0, {}, V(15, 15, 15), 0}, {1, {}, V(95, 95, 95), 1},
                         {2, {}, V(100, 100, 100), 2}};
    }
    floor[97].samples.pop_back();
    floor[98].samples[1].color = V(16, 16, 16);
    penalizeNadirOcclusions(floor, 1, 100);
    CV_Assert(floor[50].label == 0 && floor[97].label == 0 && floor[98].label == 0);
    CV_Assert(floor[99].label == 1);

    // Empty texture must still produce full coverage at the antimeridian
    // and both poles. A single input tests that uncovered pixels are counted.
    vector<Camera> cams;
    for (V axis : {V(1, 0, 0), V(-1, 0, 0), V(0, 1, 0), V(0, -1, 0), V(0, 0, 1), V(0, 0, -1)}) {
        Camera c;
        c.image = Mat(180, 180, CV_8UC3, Scalar(45, 90, 135));
        V x = unit(axis.cross(axis[2] == 0 ? V(0, 0, 1) : V(0, 1, 0)));
        V y = axis.cross(x);
        c.worldToCamera = R(x[0], x[1], x[2], y[0], y[1], y[2], axis[0], axis[1], axis[2]);
        c.pivot = 0;
        c.fx = c.fy = 76;
        cams.push_back(c);
    }
    Mat out(160, 320, CV_8UC3);
    auto noop = [](int, int) {};
    Stats full = stitch(cams, out, .13f, noop);
    CV_Assert(full.coverage == 1 && full.tracks == 0 && full.repairs.empty());
    CV_Assert(norm(out, Mat(out.size(), out.type(), Scalar(45, 90, 135)), NORM_INF) <= 1);
    cams.resize(1);
    Stats partial = stitch(cams, out, .13f, noop);
    CV_Assert(partial.coverage > 0 && partial.coverage < .5f);
}
