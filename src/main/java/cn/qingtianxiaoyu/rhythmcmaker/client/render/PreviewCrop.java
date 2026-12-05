package cn.qingtianxiaoyu.rhythmcmaker.client.render;

/** Center crop in physical pixels: both axes of the texture use the same scale. */
record PreviewCrop(float minU, float minV) {
    static PreviewCrop cover(float width, float height, int sourceWidth, int sourceHeight) {
        float targetAspect = width / height;
        float sourceAspect = sourceWidth / (float) sourceHeight;
        return new PreviewCrop(Math.max(0, (1 - targetAspect / sourceAspect) * .5f),
                Math.max(0, (1 - sourceAspect / targetAspect) * .5f));
    }
}
