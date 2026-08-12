package STOPKU.Query;

import STOPKU.disk.FlushToDisk;
import STOPKU.disk.Tools;
import STOPKU.indexing.*;
import STOPKU.disk.ReadFromDisk;
import STOPKU.indexing.BulkLoading.QueryAttr;
import com.esotericsoftware.kryo.io.Input;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.PriorityQueue;

import static STOPKU.disk.Tools.kryo;

public class BatchProcessor {
    private Quadtree quadtree;
    private int threadNum;
    private double alpha;
    private int k;
    private double threshold;

    // 数据访问器，用于在内存和硬盘之间切换数据访问
    private DataAccessor dataAccessor;

    public BatchProcessor(Quadtree quadtree, int threadNum, double alpha, int k, double threshold) {
        this.quadtree = quadtree;
        this.threadNum = threadNum;
        this.alpha = alpha;
        this.k = k;
        this.threshold = threshold;
    }

    // 初始化必要的参数
    public static int default_data_size = 2000000;
    public static int default_capacity = 30000;
    public static int default_depth = 15;
    public static int default_spatial_division = 4;
    public static int default_thread_num = 4; // 动态设置线程数
    public static double default_alpha = 0.5;
    public static int default_k = 10;
    public static int default_pos_kws = 3;
    public static int default_neg_num = 2;
    public static int default_neg_len = 2;
    public static int default_query_num = 5000; // 测试使用较小的查询数量
    public static long default_spatial_buffer_size = 200000000;
    public static double default_threshold = 1;
    public static int batchSize = 2500;
    public static double distanceThreshold = 2000;

    public static void main(String[] args) throws IOException, InterruptedException {
        double[] thresholds = {0.0, 0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1.0};
        long[] bufferSizes = {50000000, 100000000, 150000000, 200000000, 250000000, 300000000};
        int[] batchSizes = {2500,3000,3500,4000,4500,5000};
        double[] distanceThresholds = {1000000,2000000,3000000,4000000,5000000};
        int[] posKwsCounts = {1, 2, 3, 4, 5};
        int[] negNumCounts = {1, 2, 3, 4, 5};
        int[] negLenCounts = {1, 2, 3, 4, 5};
        double[] alphaValues = {0.0, 0.1, 0.3, 0.5, 0.7, 0.9, 1.0};
        int[] kValues = {5,10,50,100,500,1000,5000,10000};

        testThresholds(thresholds);
        testBufferSizes(bufferSizes);
        testBatchSizes(batchSizes);
        testDistanceThresholds(distanceThresholds);
        testPosKwsCounts(posKwsCounts);
        testNegNumCounts(negNumCounts);
        testNegLenCounts(negLenCounts);
        testAlphaValues(alphaValues);
        testKValues(kValues);
    }

    // 以下方法测试不同的参数设定
    public static void testThresholds(double[] thresholds) throws IOException, InterruptedException {

        // 读取四叉树索引
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // 调用 get_topknn_query_inst 方法生成查询列表
        ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(default_data_size, default_pos_kws, default_neg_num, default_neg_len, default_query_num);

        // 遍历每个 threshold 值
        for (double threshold : thresholds) {
            System.out.println("当前 threshold 值: " + threshold);

            // 记录开始时间
            long startTime = System.currentTimeMillis();

            // 转换为 QueryInstance 列表，使用当前的 threshold 值
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, default_alpha, default_k, threshold);

            // 创建 BatchProcessor 实例
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, default_alpha, default_k, threshold);

            // 将查询列表拆分为多个批次，每个批次大小为 batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // 初始化计时变量
            int totalQueries = queries.size();         // 总查询数量
            long totalGroupingTime = 0;                // 总分组时间（毫秒）

            // 逐个批次处理查询
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // 记录分组开始时间
                long groupingStart = System.currentTimeMillis();

                // 对当前批次的查询进行分组
                List<QueryGroup> batchGroups = groupQueries(batch,distanceThreshold);

                // 记录分组结束时间并累加
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // 预加载当前批次的组数据
                processor.preloadData(batchGroups);

                // 处理当前批次的组查询
                processor.processQueries(batchGroups,default_spatial_buffer_size);

                // 输出当前批次处理完成的信息
                System.out.println("批次 " + (i + 1) + " 已处理完成。");
            }

            // 记录查询处理的结束时间
            long endTime = System.currentTimeMillis(); // 停止计时

            // 计算总处理时间和平均处理时间
            long totalTime = endTime - startTime; // 总处理时间（毫秒）
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0; // 平均每个查询的处理时间

            // 输出结果
            System.out.println("所有查询的总处理时间: " + totalTime + " 毫秒。");
            System.out.println("所有分组操作的总时间: " + totalGroupingTime + " 毫秒。");
            System.out.println("每个查询的平均处理时间: " + String.format("%.2f", averageTimePerQuery) + " 毫秒。");

            // 建议垃圾回收
            System.gc();
        }
    }
    public static void testBufferSizes(long[] bufferSizes) throws IOException, InterruptedException {

        // Read the quadtree index
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // Generate the list of queries using get_topknn_query_inst method
        ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(default_data_size, default_pos_kws, default_neg_num, default_neg_len, default_query_num);

        // Define the list of buffer sizes to test


        // Iterate over each buffer size
        for (long bufferSize : bufferSizes) {
            System.out.println("Testing with buffer size: " + bufferSize);

            // Record the start time
            long startTime = System.currentTimeMillis();

            // Convert QueryAttr list to QueryInstance list using default settings
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, default_alpha, default_k, default_threshold);

            // Create a BatchProcessor instance with the current buffer size
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, default_alpha, default_k, default_threshold);

            // Split the query list into multiple batches, each with a size of batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // Initialize timing variables
            int totalQueries = queries.size();
            long totalGroupingTime = 0;

            // Process each batch
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // Record grouping start time
                long groupingStart = System.currentTimeMillis();

                // Group queries in the current batch
                List<QueryGroup> batchGroups = groupQueries(batch, distanceThreshold);

                // Record grouping end time and accumulate
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // Preload data for the current batch group
                processor.preloadData(batchGroups);

                // Process the queries for the current batch group
                processor.processQueries(batchGroups, bufferSize);

                System.out.println("Batch " + (i + 1) + " processed.");
            }

            // Record the end time of query processing
            long endTime = System.currentTimeMillis();

            // Calculate total and average processing time per query
            long totalTime = endTime - startTime;
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0;

            // Output the results
            System.out.println("Total processing time for all queries: " + totalTime + " ms.");
            System.out.println("Total grouping time: " + totalGroupingTime + " ms.");
            System.out.println("Average processing time per query: " + String.format("%.2f", averageTimePerQuery) + " ms.");

            // Suggest garbage collection after each buffer size test
            System.gc();
        }
    }
    public static void testBatchSizes(int[] batchSizes) throws IOException, InterruptedException {
        // Initialize necessary parameters
        Tools.init();

        // Read the quadtree index
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // Generate the list of queries using get_topknn_query_inst method
        ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(default_data_size, default_pos_kws, default_neg_num, default_neg_len, default_query_num);

        // Define the list of batch sizes to test


        // Iterate over each batch size
        for (int batchSize : batchSizes) {
            System.out.println("Testing with batch size: " + batchSize);

            // Record the start time
            long startTime = System.currentTimeMillis();

            // Convert QueryAttr list to QueryInstance list using default settings
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, default_alpha, default_k, default_threshold);

            // Create a BatchProcessor instance with default spatial buffer size
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, default_alpha, default_k, default_threshold);

            // Split the query list into multiple batches, each with the current batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // Initialize timing variables
            int totalQueries = queries.size();
            long totalGroupingTime = 0;

            // Process each batch
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // Record grouping start time
                long groupingStart = System.currentTimeMillis();

                // Group queries in the current batch
                List<QueryGroup> batchGroups = groupQueries(batch, distanceThreshold);
                System.out.println("输出"+batchGroups.size());
                // Record grouping end time and accumulate
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // Preload data for the current batch group
                processor.preloadData(batchGroups);

                // Process the queries for the current batch group
                processor.processQueries(batchGroups, default_spatial_buffer_size);

                System.out.println("Batch " + (i + 1) + " processed with batch size " + batchSize);
            }

            // Record the end time of query processing
            long endTime = System.currentTimeMillis();

            // Calculate total and average processing time per query
            long totalTime = endTime - startTime;
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0;

            // Output the results
            System.out.println("Total processing time for all queries with batch size " + batchSize + ": " + totalTime + " ms.");
            System.out.println("Total grouping time with batch size " + batchSize + ": " + totalGroupingTime + " ms.");
            System.out.println("Average processing time per query with batch size " + batchSize + ": " + String.format("%.2f", averageTimePerQuery) + " ms.");

            // Suggest garbage collection after each batch size test
            System.gc();
        }
    }
    public static void testDistanceThresholds(double[] distanceThresholds) throws IOException, InterruptedException {
        // Initialize necessary parameters
        Tools.init();

        // Read the quadtree index
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // Generate the list of queries using get_topknn_query_inst method
        ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(default_data_size, default_pos_kws, default_neg_num, default_neg_len, default_query_num);

        // Define the list of distance thresholds to test (in meters)


        // Iterate over each distance threshold
        for (double distanceThreshold : distanceThresholds) {
            System.out.println("Testing with distance threshold: " + distanceThreshold + " meters");

            // Record the start time
            long startTime = System.currentTimeMillis();

            // Convert QueryAttr list to QueryInstance list using default settings
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, default_alpha, default_k, default_threshold);

            // Create a BatchProcessor instance with default spatial buffer size
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, default_alpha, default_k, default_threshold);

            // Split the query list into multiple batches, each with the defined batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // Initialize timing variables
            int totalQueries = queries.size();
            long totalGroupingTime = 0;

            // Process each batch
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // Record grouping start time
                long groupingStart = System.currentTimeMillis();

                // Group queries in the current batch using the current distance threshold

                List<QueryGroup> batchGroups = groupQueries(batch, distanceThreshold);
                System.out.println("输出"+batch.size()+" "+ batchGroups.size());
                // Record grouping end time and accumulate
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // Preload data for the current batch group
                processor.preloadData(batchGroups);

                // Process the queries for the current batch group
                processor.processQueries(batchGroups, default_spatial_buffer_size);

                System.out.println("Batch " + (i + 1) + " processed with distance threshold " + distanceThreshold + " meters");
            }

            // Record the end time of query processing
            long endTime = System.currentTimeMillis();

            // Calculate total and average processing time per query
            long totalTime = endTime - startTime;
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0;

            // Output the results
            System.out.println("Total processing time for all queries with distance threshold " + distanceThreshold + ": " + totalTime + " ms.");
            System.out.println("Total grouping time with distance threshold " + distanceThreshold + ": " + totalGroupingTime + " ms.");
            System.out.println("Average processing time per query with distance threshold " + distanceThreshold + ": " + String.format("%.2f", averageTimePerQuery) + " ms.");

            // Suggest garbage collection after each threshold test
            System.gc();
        }
    }

    // 以下方法测试TKQN
    public static void testPosKwsCounts(int[] posKwsCounts) throws IOException, InterruptedException {
        // 初始化必要的参数
        Tools.init();

        // 读取四叉树索引
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // 定义要测试的 pos_kws 值范围


        // 遍历每个 pos_kws 值进行分组测试
        for (int pos_kws : posKwsCounts) {
            System.out.println("Testing with pos_kws count: " + pos_kws);

            // 记录开始时间
            long startTime = System.currentTimeMillis();

            // 调用 get_topknn_query_inst 方法生成具有当前 pos_kws 数量的查询列表
            ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(
                    default_data_size, pos_kws, default_neg_num, default_neg_len, default_query_num
            );

            // 转换为 QueryInstance 列表
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, default_alpha, default_k, default_threshold);

            // 创建 BatchProcessor 实例
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, default_alpha, default_k, default_threshold);

            // 将查询列表拆分为多个批次，每个批次大小为 batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // 初始化计时变量
            int totalQueries = queries.size();
            long totalGroupingTime = 0;

            // 逐个批次处理查询
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // 记录分组开始时间
                long groupingStart = System.currentTimeMillis();

                // 对当前批次的查询进行分组
                List<QueryGroup> batchGroups = groupQueries(batch, distanceThreshold);

                // 记录分组结束时间并累加
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // 预加载当前批次的组数据
                processor.preloadData(batchGroups);

                // 处理当前批次的组查询
                processor.processQueries(batchGroups, default_spatial_buffer_size);

                System.out.println("Batch " + (i + 1) + " processed for pos_kws count " + pos_kws);
            }

            // 记录查询处理的结束时间
            long endTime = System.currentTimeMillis();

            // 计算总处理时间和平均处理时间
            long totalTime = endTime - startTime;
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0;

            // 输出结果
            System.out.println("Total processing time for all queries with pos_kws " + pos_kws + ": " + totalTime + " ms.");
            System.out.println("Total grouping time with pos_kws " + pos_kws + ": " + totalGroupingTime + " ms.");
            System.out.println("Average processing time per query with pos_kws " + pos_kws + ": " + String.format("%.2f", averageTimePerQuery) + " ms.");

            // 建议垃圾回收
            System.gc();
        }
    }
    public static void testNegNumCounts(int[] negNumCounts) throws IOException, InterruptedException {
        // 初始化必要的参数
        Tools.init();

        // 读取四叉树索引
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // 定义要测试的 neg_num 值范围


        // 遍历每个 neg_num 值进行分组测试
        for (int neg_num : negNumCounts) {
            System.out.println("Testing with neg_num count: " + neg_num);

            // 记录开始时间
            long startTime = System.currentTimeMillis();

            // 调用 get_topknn_query_inst 方法生成具有当前 neg_num 数量的查询列表
            ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(
                    default_data_size, default_pos_kws, neg_num, default_neg_len, default_query_num
            );

            // 转换为 QueryInstance 列表
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, default_alpha, default_k, default_threshold);

            // 创建 BatchProcessor 实例
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, default_alpha, default_k, default_threshold);

            // 将查询列表拆分为多个批次，每个批次大小为 batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // 初始化计时变量
            int totalQueries = queries.size();
            long totalGroupingTime = 0;

            // 逐个批次处理查询
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // 记录分组开始时间
                long groupingStart = System.currentTimeMillis();

                // 对当前批次的查询进行分组
                List<QueryGroup> batchGroups = groupQueries(batch, distanceThreshold);

                // 记录分组结束时间并累加
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // 预加载当前批次的组数据
                processor.preloadData(batchGroups);

                // 处理当前批次的组查询
                processor.processQueries(batchGroups, default_spatial_buffer_size);

                System.out.println("Batch " + (i + 1) + " processed for neg_num count " + neg_num);
            }

            // 记录查询处理的结束时间
            long endTime = System.currentTimeMillis();

            // 计算总处理时间和平均处理时间
            long totalTime = endTime - startTime;
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0;

            // 输出结果
            System.out.println("Total processing time for all queries with neg_num " + neg_num + ": " + totalTime + " ms.");
            System.out.println("Total grouping time with neg_num " + neg_num + ": " + totalGroupingTime + " ms.");
            System.out.println("Average processing time per query with neg_num " + neg_num + ": " + String.format("%.2f", averageTimePerQuery) + " ms.");

            // 建议垃圾回收
            System.gc();
        }
    }
    public static void testNegLenCounts(int[] negLenCounts) throws IOException, InterruptedException {
        // 初始化必要的参数
        Tools.init();

        // 读取四叉树索引
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // 定义要测试的 neg_len 值范围


        // 遍历每个 neg_len 值进行分组测试
        for (int neg_len : negLenCounts) {
            System.out.println("Testing with neg_len count: " + neg_len);

            // 记录开始时间
            long startTime = System.currentTimeMillis();

            // 调用 get_topknn_query_inst 方法生成具有当前 neg_len 长度的查询列表
            ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(
                    default_data_size, default_pos_kws, default_neg_num, neg_len, default_query_num
            );

            // 转换为 QueryInstance 列表
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, default_alpha, default_k, default_threshold);

            // 创建 BatchProcessor 实例
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, default_alpha, default_k, default_threshold);

            // 将查询列表拆分为多个批次，每个批次大小为 batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // 初始化计时变量
            int totalQueries = queries.size();
            long totalGroupingTime = 0;

            // 逐个批次处理查询
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // 记录分组开始时间
                long groupingStart = System.currentTimeMillis();

                // 对当前批次的查询进行分组
                List<QueryGroup> batchGroups = groupQueries(batch, distanceThreshold);

                // 记录分组结束时间并累加
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // 预加载当前批次的组数据
                processor.preloadData(batchGroups);

                // 处理当前批次的组查询
                processor.processQueries(batchGroups, default_spatial_buffer_size);

                System.out.println("Batch " + (i + 1) + " processed for neg_len count " + neg_len);
            }

            // 记录查询处理的结束时间
            long endTime = System.currentTimeMillis();

            // 计算总处理时间和平均处理时间
            long totalTime = endTime - startTime;
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0;

            // 输出结果
            System.out.println("Total processing time for all queries with neg_len " + neg_len + ": " + totalTime + " ms.");
            System.out.println("Total grouping time with neg_len " + neg_len + ": " + totalGroupingTime + " ms.");
            System.out.println("Average processing time per query with neg_len " + neg_len + ": " + String.format("%.2f", averageTimePerQuery) + " ms.");

            // 建议垃圾回收
            System.gc();
        }
    }
    public static void testAlphaValues(double[] alphaValues) throws IOException, InterruptedException {
        // 初始化必要的参数
        Tools.init();

        // 读取四叉树索引
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // 定义要测试的 alpha 值范围


        // 遍历每个 alpha 值进行分组测试
        for (double alpha : alphaValues) {
            System.out.println("Testing with alpha value: " + alpha);

            // 记录开始时间
            long startTime = System.currentTimeMillis();

            // 调用 get_topknn_query_inst 方法生成具有当前 alpha 值的查询列表
            ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(
                    default_data_size, default_pos_kws, default_neg_num, default_neg_len, default_query_num
            );

            // 转换为 QueryInstance 列表，使用当前的 alpha 值
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, alpha, default_k, default_threshold);

            // 创建 BatchProcessor 实例
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, alpha, default_k, default_threshold);

            // 将查询列表拆分为多个批次，每个批次大小为 batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // 初始化计时变量
            int totalQueries = queries.size();
            long totalGroupingTime = 0;

            // 逐个批次处理查询
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // 记录分组开始时间
                long groupingStart = System.currentTimeMillis();

                // 对当前批次的查询进行分组
                List<QueryGroup> batchGroups = groupQueries(batch, distanceThreshold);

                // 记录分组结束时间并累加
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // 预加载当前批次的组数据
                processor.preloadData(batchGroups);

                // 处理当前批次的组查询
                processor.processQueries(batchGroups, default_spatial_buffer_size);

                System.out.println("Batch " + (i + 1) + " processed for alpha value " + alpha);
            }

            // 记录查询处理的结束时间
            long endTime = System.currentTimeMillis();

            // 计算总处理时间和平均处理时间
            long totalTime = endTime - startTime;
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0;

            // 输出结果
            System.out.println("Total processing time for all queries with alpha " + alpha + ": " + totalTime + " ms.");
            System.out.println("Total grouping time with alpha " + alpha + ": " + totalGroupingTime + " ms.");
            System.out.println("Average processing time per query with alpha " + alpha + ": " + String.format("%.2f", averageTimePerQuery) + " ms.");

            // 建议垃圾回收
            System.gc();
        }
    }
    public static void testKValues(int[] kValues) throws IOException, InterruptedException {
        // 初始化必要的参数
        Tools.init();

        // 读取四叉树索引
        Quadtree qt = ReadFromDisk.read_quad_tree(default_data_size, default_capacity, default_depth, default_spatial_division);

        // 定义要测试的 k 值范围


        // 遍历每个 k 值进行分组测试
        for (int k : kValues) {
            System.out.println("Testing with k value: " + k);

            // 记录开始时间
            long startTime = System.currentTimeMillis();

            // 调用 get_topknn_query_inst 方法生成具有当前 k 值的查询列表
            ArrayList<QueryAttr> queryAttrs = BulkLoading.get_topknn_query_inst(
                    default_data_size, default_pos_kws, default_neg_num, default_neg_len, default_query_num
            );

            // 转换为 QueryInstance 列表，使用当前的 k 值
            ArrayList<QueryInstance> queries = convertToQueryInstances(queryAttrs, default_alpha, k, default_threshold);

            // 创建 BatchProcessor 实例
            BatchProcessor processor = new BatchProcessor(qt, default_thread_num, default_alpha, k, default_threshold);

            // 将查询列表拆分为多个批次，每个批次大小为 batchSize
            List<List<QueryInstance>> batches = splitIntoBatches(queries, batchSize);

            // 初始化计时变量
            int totalQueries = queries.size();
            long totalGroupingTime = 0;

            // 逐个批次处理查询
            for (int i = 0; i < batches.size(); i++) {
                List<QueryInstance> batch = batches.get(i);

                // 记录分组开始时间
                long groupingStart = System.currentTimeMillis();

                // 对当前批次的查询进行分组
                List<QueryGroup> batchGroups = groupQueries(batch, distanceThreshold);

                // 记录分组结束时间并累加
                long groupingEnd = System.currentTimeMillis();
                totalGroupingTime += (groupingEnd - groupingStart);

                // 预加载当前批次的组数据
                processor.preloadData(batchGroups);

                // 处理当前批次的组查询
                processor.processQueries(batchGroups, default_spatial_buffer_size);

                System.out.println("Batch " + (i + 1) + " processed for k value " + k);
            }

            // 记录查询处理的结束时间
            long endTime = System.currentTimeMillis();

            // 计算总处理时间和平均处理时间
            long totalTime = endTime - startTime;
            double averageTimePerQuery = totalQueries > 0 ? (double) totalTime / totalQueries : 0.0;

            // 输出结果
            System.out.println("Total processing time for all queries with k " + k + ": " + totalTime + " ms.");
            System.out.println("Total grouping time with k " + k + ": " + totalGroupingTime + " ms.");
            System.out.println("Average processing time per query with k " + k + ": " + String.format("%.2f", averageTimePerQuery) + " ms.");

            // 建议垃圾回收
            System.gc();
        }
    }


    // 将 QueryAttr 列表转换为 QueryInstance 列表
    public static ArrayList<QueryInstance> convertToQueryInstances(ArrayList<QueryAttr> queryAttrs, double alpha, int k, double threshold) {
        ArrayList<QueryInstance> queryInstances = new ArrayList<>();
        for (QueryAttr qa : queryAttrs) {
            QueryInstance qi = new QueryInstance(
                    qa.lat,
                    qa.lon,
                    qa.pos_keywords,
                    qa.neg_phrases,
                    alpha,
                    k,
                    null, // 如果有 OR 关键词，可以在这里传递
                    threshold
            );
            queryInstances.add(qi);
        }
        return queryInstances;
    }

    public void preloadData(List<QueryGroup> queryGroups) throws IOException {
        for (QueryGroup group : queryGroups) {
            // 数据存储映射
            Map<Integer, Node> nodeDataMap = new HashMap<>();
            Map<String, Set<Integer>> keywordToTweetIdsMap = new HashMap<>();
            Map<Integer, TweetGeneral> tweetDataMap = new HashMap<>();
            Map<Integer, Set<Integer>> tweetIdToNodeIdMap = new HashMap<>();

            // 新增的映射，用于暂存每个推文的关键词和对应的权重
            Map<Integer, List<String>> tweetIdToWords = new HashMap<>();
            Map<Integer, List<Double>> tweetIdToWeights = new HashMap<>();

            // 用于存储每个节点的关键词对应的 TweetWeight 对象
            Map<Integer, Map<String, TweetWeight>> nodeKeywordToTweetWeightMap = new HashMap<>();
            Map<String, HashSet<Integer>> keywordToTweetIdSetMap = new HashMap<>();
            Set<Integer> tweetIdsToLoad = new HashSet<>();
            Set<String> keywordsToLoad = new HashSet<>();

            // 1. 计算查询组的 MBR（最小外接矩形）
            double minLat = Double.MAX_VALUE, maxLat = -Double.MAX_VALUE;
            double minLon = Double.MAX_VALUE, maxLon = -Double.MAX_VALUE;
            for (QueryInstance qi : group.getQueries()) {
                double lat = qi.get_lat();
                double lon = qi.get_lon();
                if (lat < minLat) minLat = lat;
                if (lat > maxLat) maxLat = lat;
                if (lon < minLon) minLon = lon;
                if (lon > maxLon) maxLon = lon;

                // 收集查询中的关键词
                keywordsToLoad.addAll(Arrays.asList(qi.get_pos_keywords()));
                // 如果有 OR 关键词，也需要收集
                if (qi.get_or_keywords() != null) {
                    keywordsToLoad.addAll(Arrays.asList(qi.get_or_keywords()));
                }
                // 收集负面关键词
                if (qi.get_neg_keywords() != null) {
                    for (String[] negPhrase : qi.get_neg_keywords()) {
                        keywordsToLoad.addAll(Arrays.asList(negPhrase));
                    }
                }
            }
            // 2. 查找与 MBR 相交的节点
            List<Node> intersectingNodes = new ArrayList<>();
            findIntersectingNodes(quadtree.get_root(), minLat, maxLat, minLon, maxLon, intersectingNodes);
//            System.out.println("相交结点总数: " + intersectingNodes.size());
            // 3. 预加载节点数据和相关的关键词及权重
            List<Node> allLeafNodes = new ArrayList<>();
            getAllLeafNodes(quadtree.get_root(), allLeafNodes);
//            System.out.println("总数: " + allLeafNodes.size());
            for (Node node : intersectingNodes) {
                int nodeId = node.get_node_id();
                // 检查是否已经加载过节点数据
                if (!nodeDataMap.containsKey(nodeId)) {
                    nodeDataMap.put(nodeId, node);

                    // 加载节点的 SpatialTweets 和 GridInNodes
                    SpatialBufferEntry sbe = read_leaf_nodes_objs(nodeId, false);

                    // 将加载的数据存储到节点对象中
                    node.set_id_to_spatial(sbe.get_id_to_spatial_map());
                    node.set_grid_map(sbe.get_grid_map());
                    node.setDataFileSize(sbe.get_size());


                    // 加载节点内的关键词权重索引
                    HashMap<String, TweetWeightIndexHashVal> word_tweet_weight_map = node.get_weight_index();

                    if (word_tweet_weight_map == null) {
//                        System.out.println("节点 ID: " + nodeId + " 的 weightIndexHashVal 为 null。");
                        continue; // 跳过该节点，或根据需要处理
                    }

                    // 创建节点的关键词到 TweetWeight 的映射
                    Map<String, TweetWeight> keywordToTweetWeightMap = new HashMap<>();

                    for (String keyword : keywordsToLoad) {
                        TweetWeightIndexHashVal twiHashVal = word_tweet_weight_map.get(keyword);
                        if (twiHashVal != null) {
                            // 创建 TweetWeightIndex 对象
                            TweetWeightIndex twi = new TweetWeightIndex(keyword, twiHashVal.get_indicator());
                            // 使用转换后的 TweetWeightIndex
                            TweetWeight tw = ReadFromDisk.read_tweet_weights_using_index(twi, nodeId, kryo);

                            HashSet<Integer> tweetIdSet = ReadFromDisk.read_tweet_hashset_using_index(twi, nodeId, kryo);
                            if (tweetIdSet != null) {
                                keywordToTweetIdSetMap.put(keyword, tweetIdSet);
                            }

                            if (tw != null) {
                                keywordToTweetWeightMap.put(keyword, tw);

                                HashMap<Integer, Double> tweetWeights = tw.get_hash();
                                for (Map.Entry<Integer, Double> entry : tweetWeights.entrySet()) {
                                    int tweetId = entry.getKey();
                                    double weight = entry.getValue();

                                    keywordToTweetIdsMap.computeIfAbsent(keyword, k -> new HashSet<>()).add(tweetId);
                                    tweetIdsToLoad.add(tweetId);
                                    // 填充 tweetIdToNodeIdMap
                                    tweetIdToNodeIdMap.computeIfAbsent(tweetId, k -> new HashSet<>()).add(nodeId);

                                    // 收集每个推文的关键词和对应的权重
                                    tweetIdToWords.computeIfAbsent(tweetId, k -> new ArrayList<>()).add(keyword);
                                    tweetIdToWeights.computeIfAbsent(tweetId, k -> new ArrayList<>()).add(weight);
                                }
                            }
                        }
                    }

                    // 将关键词到 TweetWeight 的映射存储到节点中
                    node.set_keywordToTweetWeightMap(keywordToTweetWeightMap);
                    node.setKeywordToTweetIdSetMap(keywordToTweetIdSetMap);
                    nodeKeywordToTweetWeightMap.put(nodeId, keywordToTweetWeightMap);
                }
            }
            // 4. 加载推文数据
            for (int tweetId : tweetIdsToLoad) {
                Set<Integer> nodeIds = tweetIdToNodeIdMap.get(tweetId);
                boolean tweetFound = false;
                if (nodeIds != null) {
                    for (Integer nodeId : nodeIds) {
                        Node node = nodeDataMap.get(nodeId);
                        if (node != null) {
                            HashMap<Integer, Integer> textualIndex = node.get_textual_index();
                            if (textualIndex != null && textualIndex.containsKey(tweetId)) {
                                int fileId = textualIndex.get(tweetId);

                                // 调用方法读取推文文本数据
                                TweetTexual tt = ReadFromDisk.read_tweet_textual_using_id(tweetId, fileId, nodeId, kryo);
                                //System.out.println("读取推文 ID: " + tweetId + ", 文件 ID: " + fileId + ", 节点 ID: " + nodeId);

                                // 检查推文文本是否成功读取
                                if (tt != null) {
                                    // 获取推文的关键词列表和权重
                                    List<String> wordsList = tweetIdToWords.get(tweetId);
                                    List<Double> weightsList = tweetIdToWeights.get(tweetId);

                                    String[] wordsArray = null;
                                    double[] weightsArray = null;

                                    if (wordsList != null && weightsList != null) {
                                        wordsArray = wordsList.toArray(new String[0]);
                                        weightsArray = new double[weightsList.size()];
                                        for (int i = 0; i < weightsList.size(); i++) {
                                            weightsArray[i] = weightsList.get(i);
                                        }
                                    }

                                    // 创建新的 TweetGeneral 对象
                                    TweetGeneral tg = new TweetGeneral(
                                            tt.get_tid(),
                                            wordsArray,
                                            weightsArray,
                                            tt.get_strings() // 您的 TweetGeneral 类中 strings 是 String[] 类型
                                    );
                                    tweetDataMap.put(tweetId, tg);

                                    // 标记推文已找到
                                    tweetFound = true;
                                    break; // 结束对节点的遍历
                                }
                            }
                        }
                    }
                }
                if (!tweetFound) {
                    System.out.println("未找到推文 ID: " + tweetId + " 所属的节点。");
                }
            }

            // 5. 创建数据访问器，传递所有四个必要的映射
            dataAccessor = new InMemoryDataAccessor(nodeDataMap, tweetDataMap, keywordToTweetIdsMap, tweetIdToNodeIdMap, quadtree);

        }
    }
    /**
     * 递归查找与给定 MBR 相交的叶节点
     *
     * @param node              当前节点
     * @param minLat            查询 MBR 的最小纬度
     * @param maxLat            查询 MBR 的最大纬度
     * @param minLon            查询 MBR 的最小经度
     * @param maxLon            查询 MBR 的最大经度
     * @param intersectingNodes 存储相交的叶节点列表
     */
    private void findIntersectingNodes(Node node, double minLat, double maxLat, double minLon, double maxLon, List<Node> intersectingNodes) {
        if (node == null) return;

        // 获取节点的经纬度范围
        double nodeMinLat = node.get_min_lat();
        double nodeMaxLat = node.get_max_lat();
        double nodeMinLon = node.get_min_lon();
        double nodeMaxLon = node.get_max_lon();

        // 判断节点的区域是否与查询的 MBR 相交
        if (rectanglesIntersect(minLat, maxLat, minLon, maxLon, nodeMinLat, nodeMaxLat, nodeMinLon, nodeMaxLon)) {
            if (node.is_leaf()) {
                intersectingNodes.add(node);
            } else {
                // 递归检查子节点
                Node[] children = node.get_child_nodes();
                if (children != null) {
                    for (Node child : children) {
                        findIntersectingNodes(child, minLat, maxLat, minLon, maxLon, intersectingNodes);
                    }
                }
            }
        }
    }

    /**
     * 判断两个矩形是否相交
     *
     * @param minLat1 第一个矩形的最小纬度
     * @param maxLat1 第一个矩形的最大纬度
     * @param minLon1 第一个矩形的最小经度
     * @param maxLon1 第一个矩形的最大经度
     * @param minLat2 第二个矩形的最小纬度
     * @param maxLat2 第二个矩形的最大纬度
     * @param minLon2 第二个矩形的最小经度
     * @param maxLon2 第二个矩形的最大经度
     * @return 如果两个矩形相交，返回 true；否则返回 false
     */
    private boolean rectanglesIntersect(double minLat1, double maxLat1, double minLon1, double maxLon1,
                                        double minLat2, double maxLat2, double minLon2, double maxLon2) {
        boolean latOverlap = maxLat1 >= minLat2 && minLat1 <= maxLat2;
        boolean lonOverlap = maxLon1 >= minLon2 && minLon1 <= maxLon2;
        return latOverlap && lonOverlap;
    }

    /**
     * 处理查询，包含查询分组和并行处理
     *
     * @param queryGroups 要处理的查询群组
     * @throws IOException
     * @throws InterruptedException
     */
    public void processQueries(List<QueryGroup> queryGroups, long buffersize) throws IOException, InterruptedException {
        // 创建线程池
        ExecutorService executor = Executors.newFixedThreadPool(threadNum);
        List<Future<Void>> futures = new ArrayList<>();

        // 提交任务
        for (QueryGroup group : queryGroups) {
            Callable<Void> task = () -> {
                processQueryGroup(group,buffersize);
                return null;
            };
            Future<Void> future = executor.submit(task);
            futures.add(future);

            // 输出组的大小
//            System.out.println("正在处理一个包含 " + group.getSize() + " 个查询的组。");
        }

        // 等待所有任务完成
        for (Future<Void> future : futures) {
            try {
                future.get();
            } catch (ExecutionException e) {
                e.printStackTrace();
            }
        }

        // 关闭线程池
        executor.shutdown();
    }

    /**
     * 处理单个查询组
     *
     * @param group 查询组
     * @throws IOException
     */
    private void processQueryGroup(QueryGroup group, long spatial_buffer_size) throws IOException, InterruptedException {
        // 提供 OptQueryProcessorWithMemory 构造函数所需的参数
        Quadtree qt = this.quadtree;
        int num_thread = this.threadNum;// 设置合适的 spatial buffer size

        // 创建 OptQueryProcessorWithMemory 实例
        OptQueryProcessorWithMemory queryProcessor = new OptQueryProcessorWithMemory(qt, num_thread, spatial_buffer_size, dataAccessor);

        // 处理组中的每个查询
        for (QueryInstance qi : group.getQueries()) {
            PriorityQueue<ResultTweet> results = queryProcessor.process_query(qi);

        }
    }

    /**
     * 优化后的查询分组方法：基于网格的聚类，避免O(n²)复杂度
     *
     * @param queries 要分组的查询列表
     * @return 分组后的查询列表
     */
    private static List<QueryGroup> groupQueries(List<QueryInstance> queries, double distanceThreshold) {
        double gridSize = distanceThreshold / 111320.0; // 将米转换为纬度/经度差（大约值）

        // 使用 ConcurrentHashMap 以支持并行操作
        Map<String, List<QueryInstance>> gridMap = new ConcurrentHashMap<>();

        // 将每个查询分配到相应的网格
        queries.parallelStream().forEach(qi -> {
            int gridX = (int) (qi.get_lon() / gridSize);
            int gridY = (int) (qi.get_lat() / gridSize);
            String gridKey = gridX + "_" + gridY;
            gridMap.computeIfAbsent(gridKey, k -> Collections.synchronizedList(new ArrayList<>())).add(qi);
        });

        // 将每个网格的查询封装为一个 QueryGroup
        List<QueryGroup> clusters = new ArrayList<>();
        gridMap.values().forEach(cluster -> {
            clusters.add(new QueryGroup(new ArrayList<>(cluster)));
        });
        return clusters;
    }

    /**
     * 将一个列表拆分为多个批次，每个批次的大小不超过 batchSize
     *
     * @param list      要拆分的列表
     * @param batchSize 每个批次的最大大小
     * @param <T>       列表元素的类型
     * @return 拆分后的批次列表
     */
    public static <T> List<List<T>> splitIntoBatches(List<T> list, int batchSize) {
        List<List<T>> batches = new ArrayList<>();
        int total = list.size();
        for (int i = 0; i < total; i += batchSize) {
            batches.add(new ArrayList<>(list.subList(i, Math.min(total, i + batchSize))));
        }
        return batches;
    }

    /**
     * 获取四叉树中的所有叶节点
     *
     * @param node 当前节点
     * @param leafNodes 存储所有叶节点的列表
     */
    private void getAllLeafNodes(Node node, List<Node> leafNodes) {
        if (node == null) return;

        if (node.is_leaf()) {
            leafNodes.add(node);
        } else {
            Node[] children = node.get_child_nodes();
            if (children != null) {
                for (Node child : children) {
                    getAllLeafNodes(child, leafNodes);
                }
            }
        }
    }

    public SpatialBufferEntry read_leaf_nodes_objs(int node_id, boolean booleanKNN) throws IOException {
        if (!booleanKNN) {
            long file_size = new File(FlushToDisk.TREE + "/" + node_id + "/SpatialMap.bin").length();
            Input input = new Input(new FileInputStream(FlushToDisk.TREE + "/" + node_id + "/SpatialMap.bin"));
            HashMap<Integer, SpatialTweet> id_to_spatial = kryo.readObject(input, HashMap.class);
            input.close();

            file_size += new File(FlushToDisk.TREE + "/" + node_id + "/Grids.bin").length();
            input = new Input(new FileInputStream(FlushToDisk.TREE + "/" + node_id + "/Grids.bin"));
            HashMap<Integer, Node.GridInNode> grid_map = kryo.readObject(input, HashMap.class);
            input.close();

            return new SpatialBufferEntry(id_to_spatial, grid_map, file_size);
        } else {
            long file_size = new File(FlushToDisk.TREE + "/" + node_id + "/SpatialMap.bin").length();
            Input input = new Input(new FileInputStream(FlushToDisk.TREE + "/" + node_id + "/SpatialMap.bin"));
            HashMap<Integer, SpatialTweet> id_to_spatial = kryo.readObject(input, HashMap.class);
            input.close();
            return new SpatialBufferEntry(id_to_spatial, file_size);
        }
    }


}