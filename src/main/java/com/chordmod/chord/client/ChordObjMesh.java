package com.chordmod.chord.client;

import net.minecraft.world.phys.Vec3;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.*;

record ChordObjMesh(List<Face> faces) {
    record Face(Vec3 a, Vec3 b, Vec3 c, Vec3 normal, String group) {}

    ChordObjMesh {
        faces = List.copyOf(faces);
    }

    private static int index(String token, int size) throws IOException {
        int i = Integer.parseInt(token.split("/", 2)[0]);
        int n = i < 0 ? size + i : i - 1;
        if (n < 0 || n >= size) throw new IOException("Bad OBJ index");
        return n;
    }

    // Both shipped meshes are closed. Each directed edge must have one opposite.
    private static long edge(int a, int b) {
        return ((long)a << 32) | (b & 0xffffffffL);
    }

    static ChordObjMesh parse(BufferedReader reader) throws IOException {
        var vertices = new ArrayList<Vec3>();
        var faces = new ArrayList<Face>();
        var edges = new HashSet<Long>();
        var volumes = new HashMap<String, Double>();
        String group = "";
        for (String line; (line = reader.readLine()) != null;) {
            String[] fields = line.split("#",2)[0].trim().split("\\s+");
            switch (fields[0]) {
                case "o", "g" -> group = fields.length > 1 ? fields[1] : "";
                case "v" -> {
                    // -90 degrees about X preserves winding.
                    Vec3 v = new Vec3(Double.parseDouble(fields[1]), Double.parseDouble(fields[3]),
                            -Double.parseDouble(fields[2]));
                    if (!(v.lengthSqr() < 1e6) || vertices.size() >= 4096) throw new IOException("Bad vertex");
                    vertices.add(v);
                }
                case "f" -> {
                    if (fields.length < 4 || fields.length > 66) throw new IOException("Bad polygon");
                    var polygon = new ArrayList<Integer>();
                    for (int i=1;i<fields.length;i++) polygon.add(index(fields[i],vertices.size()));
                    Vec3 area = Vec3.ZERO;
                    for (int i=0;i<polygon.size();i++)
                        area = area.add(vertices.get(polygon.get(i)).cross(vertices.get(polygon.get((i+1)%polygon.size()))));
                    if (area.length() <= 1e-12) throw new IOException("Collapsed face");
                    Vec3 normal = area.scale(1/area.length());
                    while (polygon.size() >= 3) {
                        int i = ear(polygon,vertices,normal);
                        int first = polygon.get((i+polygon.size()-1)%polygon.size());
                        int prev = polygon.get(i), next = polygon.get((i+1)%polygon.size());
                        polygon.remove(i);
                        Vec3 a = vertices.get(first), b = vertices.get(prev), c = vertices.get(next);
                        Vec3 cross = b.subtract(a).cross(c.subtract(a));
                        double len = cross.length();
                        if (!(len > 1e-12) || faces.size() >= 4096 || !edges.add(edge(first,prev))
                                || !edges.add(edge(prev,next)) || !edges.add(edge(next,first)))
                            throw new IOException("Invalid face or winding");
                        Vec3 unit = cross.scale(1/len);
                        if (normal.dot(unit) < (fields.length == 5 ? .5 : .999)) throw new IOException("Warped polygon");
                        faces.add(new Face(a,b,c,unit,group));
                        volumes.merge(group,a.dot(cross),Double::sum);
                    }
                }
            }
        }
        for (long key : edges)
            if (!edges.contains(Long.rotateLeft(key,32))) throw new IOException("Open mesh");
        if (faces.isEmpty() || volumes.values().stream().anyMatch(v -> v <= 0))
            throw new IOException("Empty or inverted mesh");
        return new ChordObjMesh(faces);
    }

    // Project onto the face normal. Concave star caps and carved mouths have no safe fan.
    private static int ear(List<Integer> ring, List<Vec3> vertices, Vec3 normal) throws IOException {
        int n = ring.size();
        outer: for (int i=0;i<n;i++) {
            Vec3 a = vertices.get(ring.get((i+n-1)%n)), b = vertices.get(ring.get(i));
            Vec3 c = vertices.get(ring.get((i+1)%n));
            Vec3 ab = b.subtract(a), bc = c.subtract(b), ca = a.subtract(c);
            if (ab.cross(bc).dot(normal) <= 1e-12) continue;
            for (int index : ring) {
                Vec3 v = vertices.get(index);
                if (v == a || v == b || v == c) continue;
                if (ab.cross(v.subtract(a)).dot(normal) >= -1e-12
                        && bc.cross(v.subtract(b)).dot(normal) >= -1e-12
                        && ca.cross(v.subtract(c)).dot(normal) >= -1e-12) continue outer;
            }
            return i;
        }
        throw new IOException("Invalid polygon");
    }
}
