package cn.qingtianxiaoyu.rhythmcmaker.client;

record SceneThumbView(double[] eye, double[] center,
                      double left, double right, double bottom, double top,
                      double near, double far) {
    static final int WIDTH = 800;
    static final int HEIGHT = 450;
    private static final double[] DIRECTION = normalize(0.75, 0.85, 1);
    private static final double MARGIN = 1.08;

    static SceneThumbView of(int width, int height, int length) {
        double[] center = {width / 2.0, height / 2.0, length / 2.0};
        double distance = Math.sqrt((double) width * width + (double) height * height + (double) length * length) * 2;
        double[] eye = {center[0] + DIRECTION[0] * distance, center[1] + DIRECTION[1] * distance,
                center[2] + DIRECTION[2] * distance};
        double[][] basis = basis(eye, center);
        double minX = Double.POSITIVE_INFINITY;
        double maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY;
        double maxY = Double.NEGATIVE_INFINITY;
        for (int x : new int[]{0, width}) for (int y : new int[]{0, height}) for (int z : new int[]{0, length}) {
            double[] point = toCamera(basis, eye, x, y, z);
            minX = Math.min(minX, point[0]);
            maxX = Math.max(maxX, point[0]);
            minY = Math.min(minY, point[1]);
            maxY = Math.max(maxY, point[1]);
        }
        double aspect = (double) WIDTH / HEIGHT;
        double halfWidth = (maxX - minX) / 2 * MARGIN;
        double halfHeight = (maxY - minY) / 2 * MARGIN;
        if (halfWidth / halfHeight > aspect) halfHeight = halfWidth / aspect;
        else halfWidth = halfHeight * aspect;
        double centerX = (minX + maxX) / 2;
        double centerY = (minY + maxY) / 2;
        return new SceneThumbView(eye, center, centerX - halfWidth, centerX + halfWidth,
                centerY - halfHeight, centerY + halfHeight, 0.1, distance * 3);
    }

    // Project occupied voxel centres, then expand by the half-extents of one cube.
    // Empty selection margins and gaps between wings should not dictate the camera scale.
    static SceneThumbView gallery(int width,int height,int depth,int[] positions,int pixelsX,int pixelsY){
        SceneThumbView base=of(width,height,depth);
        if(positions.length==0)return base;
        double[][] axes=basis(base.eye,base.center);
        double[] lo={Double.POSITIVE_INFINITY,Double.POSITIVE_INFINITY};
        double[] hi={Double.NEGATIVE_INFINITY,Double.NEGATIVE_INFINITY};
        for(int k:positions){
            double x=k%width+.5-base.center[0],y=k/width%height+.5-base.center[1],z=k/width/height+.5-base.center[2];
            for(int i=0;i<2;i++){
                double v=dot(axes[i],x,y,z);
                lo[i]=Math.min(lo[i],v);hi[i]=Math.max(hi[i],v);
            }
        }
        double cx=(lo[0]+hi[0])*.5,cy=(lo[1]+hi[1])*.5;
        double scale=0;
        for(int i=0;i<2;i++){
            double span=hi[i]-lo[i];
            for(double v:axes[i])span+=Math.abs(v);
            scale=Math.max(scale,span/(i==0?pixelsX:pixelsY));
        }
        double halfW=scale*pixelsX*.5*MARGIN,halfH=scale*pixelsY*.5*MARGIN;
        return new SceneThumbView(base.eye,base.center,cx-halfW,cx+halfW,cy-halfH,cy+halfH,base.near,base.far);
    }

    private static double[][] basis(double[] eye, double[] center) {
        double[] forward = normalize(center[0] - eye[0], center[1] - eye[1], center[2] - eye[2]);
        double[] right = normalize(cross(forward, new double[]{0, 1, 0}));
        double[] up = cross(right, forward);
        return new double[][]{right, up, forward};
    }

    private static double[] toCamera(double[][] basis, double[] eye, double x, double y, double z) {
        double dx = x - eye[0], dy = y - eye[1], dz = z - eye[2];
        return new double[]{dot(basis[0], dx, dy, dz), dot(basis[1], dx, dy, dz),
                -dot(basis[2], dx, dy, dz)};
    }

    private static double dot(double[] vector, double x, double y, double z) {
        return vector[0] * x + vector[1] * y + vector[2] * z;
    }

    private static double[] cross(double[] a, double[] b) {
        return new double[]{a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2],
                a[0] * b[1] - a[1] * b[0]};
    }

    private static double[] normalize(double... vector) {
        double length = Math.sqrt(vector[0] * vector[0] + vector[1] * vector[1] + vector[2] * vector[2]);
        return new double[]{vector[0] / length, vector[1] / length, vector[2] / length};
    }
}
