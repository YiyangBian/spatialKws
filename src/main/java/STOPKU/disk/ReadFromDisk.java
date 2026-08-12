package STOPKU.disk;

import STOPKU.indexing.*;
import STOPKU.indexing.Node;
import com.esotericsoftware.kryo.Kryo;
import com.esotericsoftware.kryo.io.Input;

import java.io.*;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Objects;

import static STOPKU.disk.Tools.kryo;

public class ReadFromDisk {

    public static Quadtree read_quad_tree(int dataset_size , int c , int depth , int spatial_div) throws IOException {
        FlushToDisk.ROOT = FlushToDisk.BASE + (dataset_size / 1000000) + "m" + "c" + c + "d" + depth + "d" + spatial_div;
        FlushToDisk.TREE = FlushToDisk.ROOT + "/TreeNode";
        FlushToDisk.TWEETS = FlushToDisk.ROOT + "/TweetTermWeight";

        Input input = new Input(new FileInputStream(FlushToDisk.TREE + "/tree.bin"));
        Quadtree qt =  kryo.readObject(input, Quadtree.class);
        input.close();
        return qt;
    }


    public static TweetWeight read_tweet_weights_using_index(TweetWeightIndex twi, int node_id, Kryo kryo) throws IOException {
        if (twi == null) {
            return null;
        }
        int indicator = twi.get_indicator();
        String word = twi.get_word();

        String filePath;
        if (indicator != -1) { // indicating this is an infrequent item
            filePath = FlushToDisk.TREE + "/" + node_id + "/InfrequentTweetWeight/" + indicator + ".bin";
            File infrequentFile = new File(filePath);
            if (!infrequentFile.exists()) {
                return null; // 文件不存在，返回 null
            }

            Input input = new Input(new FileInputStream(filePath));
            ArrayList<WordWeightList> wwls = kryo.readObject(input, ArrayList.class);
            input.close();
            for (WordWeightList wwl : wwls) {
                if (word.equals(wwl.get_word())) {
                    return new TweetWeight(word, wwl);
                }
            }
        } else {
            filePath = FlushToDisk.TREE + "/" + node_id + "/FrequentTweetWeight/" + word + ".bin";
            File frequentFile = new File(filePath);
            if (!frequentFile.exists()) {
                return null; // 文件不存在，返回 null
            }

            Input input = new Input(new FileInputStream(filePath));
            WordWeightList wwl = kryo.readObject(input, WordWeightList.class);
            input.close();

            return new TweetWeight(word, wwl);
        }

        return null; // 如果没有找到相应的权重，返回 null
    }


    public static HashSet<Integer> read_tweet_hashset_using_index(TweetWeightIndex twi , int node_id , Kryo kryo) throws IOException {
        if(twi == null)
        {
            return null;
        }
        int indicator = twi.get_indicator();
        String word = twi.get_word();

        if(indicator != -1) //indicating this is an infrequent item
        {
            Input input = new Input(new FileInputStream(FlushToDisk.TREE + "/" + node_id + "/InfrequentTweetIDSet/" + indicator + ".bin"));
            HashMap<String , HashSet<Integer>> set_map = kryo.readObject(input , HashMap.class);
            input.close();
            return set_map.get(word);
        }

        else
        {
            Input input = new Input(new FileInputStream(FlushToDisk.TREE + "/" + node_id + "/FrequentTweetIDSet/" + word + ".bin"));
            HashMap<String , HashSet<Integer>> set_map = kryo.readObject(input , HashMap.class);
            input.close();
            return set_map.get(word);
        }


    }



    //do not need to verify whether the tid exists, because this function is called only when it is sure that this tweet will be search
    public static TweetTexual read_tweet_textual_using_id(int tid , int file_id , int node_id , Kryo kryo) throws IOException {


        Input input = new Input(new FileInputStream(FlushToDisk.TREE + "/" + node_id + "/TweetTextual/" + file_id + ".bin"));
        ArrayList<TweetTexual> tts = kryo.readObject(input , ArrayList.class);
        input.close();


        for(TweetTexual tt : tts)
        {
            int id = tt.get_tid();
            String[] strings = tt.get_strings();

            if(id == tid)
            {
                return new TweetTexual(id , strings);
            }
        }

        return null;
    }
    // 添加的新方法从这里开始

    /**
     * 根据节点 ID 从磁盘读取节点数据
     */
    public static Node read_node_by_id(int node_id) throws IOException {
        String nodeDirPath = FlushToDisk.TREE + "/" + node_id;
        File nodeDir = new File(nodeDirPath);
        if (!nodeDir.exists() || !nodeDir.isDirectory()) {
            throw new FileNotFoundException("节点目录未找到或不是目录: " + nodeDirPath);
        }

        // 读取 SpatialMap.bin
        String spatialMapPath = nodeDirPath + "/SpatialMap.bin";
        File spatialMapFile = new File(spatialMapPath);
        if (!spatialMapFile.exists()) {
            throw new FileNotFoundException("SpatialMap 文件未找到: " + spatialMapPath);
        }
        Input spatialInput = new Input(new FileInputStream(spatialMapPath));
        HashMap<Integer, SpatialTweet> spatialMap = kryo.readObject(spatialInput, HashMap.class);
        spatialInput.close();

        // 读取 Grids.bin
        String gridsPath = nodeDirPath + "/Grids.bin";
        File gridsFile = new File(gridsPath);
        if (!gridsFile.exists()) {
            throw new FileNotFoundException("Grids 文件未找到: " + gridsPath);
        }
        Input gridsInput = new Input(new FileInputStream(gridsPath));
        HashMap<Integer, Node.GridInNode> gridMap = kryo.readObject(gridsInput, HashMap.class);
        gridsInput.close();

        // 创建 Node 对象并设置相关数据
        Node node = new Node();
        node.set_node_id(node_id);
        node.set_weight_index(new HashMap<>()); // 初始化为空，后续可根据需要填充
        node.set_textual_index(new HashMap<>()); // 初始化为空，后续可根据需要填充

        // 根据需要，您可以将 spatialMap 和 gridMap 赋值给 Node 对象的相关属性
        // 例如：
        node.set_id_to_spatial(spatialMap);
        node.set_grid_map(gridMap);

        return node;
    }

    /**
     * 根据关键词读取对应的 Tweet IDs
     *
     * @param node_id 节点 ID
     * @param keyword 关键词
     * @return 包含 Tweet IDs 的 HashSet
     * @throws IOException 如果读取文件失败
     */
    public static HashSet<Integer> read_tweet_ids_by_keyword(int node_id, String keyword) throws IOException {
        String nodeDirPath = FlushToDisk.TREE + "/" + node_id;
        String invertedSetPath = nodeDirPath + "/InfrequentTweetIDSet/" + keyword + ".bin";
        File invertedSetFile = new File(invertedSetPath);
        if (invertedSetFile.exists()) {
            Input input = new Input(new FileInputStream(invertedSetPath));
            HashMap<String, HashSet<Integer>> set_map = kryo.readObject(input, HashMap.class);
            input.close();
            return set_map.getOrDefault(keyword, new HashSet<>());
        } else {
            // 尝试读取 FrequentTweetIDSet
            String frequentSetPath = nodeDirPath + "/FrequentTweetIDSet/" + keyword + ".bin";
            File frequentSetFile = new File(frequentSetPath);
            if (frequentSetFile.exists()) {
                Input input = new Input(new FileInputStream(frequentSetPath));
                HashMap<String, HashSet<Integer>> set_map = kryo.readObject(input, HashMap.class);
                input.close();
                return set_map.getOrDefault(keyword, new HashSet<>());
            } else {
                // 如果都不存在，返回空集合
                return new HashSet<>();
            }
        }
    }

    /**
     * 根据关键词和节点 ID 读取对应的 TweetWeight
     *
     * @param twi      TweetWeightIndex 对象
     * @param node_id  节点 ID
     * @return TweetWeight 对象
     * @throws IOException 如果读取文件失败
     */
    public static TweetWeight read_tweet_weights_using_index(TweetWeightIndex twi, int node_id) throws IOException {
        if (twi == null) {
            return null;
        }
        int indicator = twi.get_indicator();
        String word = twi.get_word();

        String nodeDirPath = FlushToDisk.TREE + "/" + node_id;
        if (indicator != -1) { // 代表这是一个不常见的关键词
            String infreqWeightPath = nodeDirPath + "/InfrequentTweetWeight/" + indicator + ".bin";
            File infreqWeightFile = new File(infreqWeightPath);
            if (!infreqWeightFile.exists()) {
                System.err.println("InfrequentTweetWeight 文件未找到: " + infreqWeightPath);
                return null;
            }
            Input input = new Input(new FileInputStream(infreqWeightPath));
            ArrayList<WordWeightList> wwls = kryo.readObject(input, ArrayList.class);
            input.close();
            for (WordWeightList wwl : wwls) {
                if (word.equals(wwl.get_word())) {
                    return new TweetWeight(word, wwl);
                }
            }
        } else { // 代表这是一个常见的关键词
            String freqWeightPath = nodeDirPath + "/FrequentTweetWeight/" + word + ".bin";
            File freqWeightFile = new File(freqWeightPath);
            if (!freqWeightFile.exists()) {
                System.err.println("FrequentTweetWeight 文件未找到: " + freqWeightPath);
                return null;
            }
            Input input = new Input(new FileInputStream(freqWeightPath));
            WordWeightList wwl = kryo.readObject(input, WordWeightList.class);
            input.close();
            return new TweetWeight(word, wwl);
        }

        return null;
    }

    /**
     * 根据节点 ID 和 Tweet ID 读取 TweetTexual 数据
     *
     * @param node_id 节点 ID
     * @param tid     Tweet ID
     * @return TweetTexual 对象，如果未找到则返回 null
     * @throws IOException 如果读取文件失败
     */
    public static TweetTexual read_tweet_textual_using_id(int node_id, int tid) throws IOException {
        String nodeDirPath = FlushToDisk.TREE + "/" + node_id;
        String textualDirPath = nodeDirPath + "/TweetTextual";

        File textualDir = new File(textualDirPath);
        if (!textualDir.exists() || !textualDir.isDirectory()) {
            throw new FileNotFoundException("TweetTextual 目录未找到或不是目录: " + textualDirPath);
        }

        // 遍历所有的 .bin 文件，查找对应的 Tweet ID
        for (File textualFile : Objects.requireNonNull(textualDir.listFiles((dir, name) -> name.endsWith(".bin")))) {
            Input input = new Input(new FileInputStream(textualFile));
            ArrayList<TweetTexual> tts = kryo.readObject(input, ArrayList.class);
            input.close();

            for (TweetTexual tt : tts) {
                if (tt.get_tid() == tid) {
                    return tt;
                }
            }
        }

        // 如果未找到，返回 null
        return null;
    }

    /**
     * 根据 Tweet ID 从磁盘读取 TweetGeneral 数据
     *
     * @param tweet_id Tweet ID
     * @return TweetGeneral 对象，如果未找到则返回 null
     * @throws IOException 如果读取文件失败
     */
    public static TweetGeneral read_tweet_by_id(int node_id, int tweet_id) throws IOException {
        // 首先，根据 Tweet ID 查找所在节点
        // 假设有一个全局索引或其他机制来定位 Tweet 所在节点
        // 这里假设 Tweet ID 包含节点信息或通过其他方式获取节点 ID

        // 这里需要根据实际情况实现获取节点 ID 的逻辑
        // 例如，通过一个映射表或其他索引方法
        // 为了示例，假设已知 node_id

        // 读取 TweetTexual 数据
        TweetTexual tt = read_tweet_textual_using_id(node_id, tweet_id);
        if (tt == null) {
            // 如果未找到，尝试其他方式（如全局文件）读取
            // 根据 FlushToDisk.java 的实现，推文数据是分散存储的，这里直接返回 null
            return null;
        }

        // 根据推文文本和其他信息构建 TweetGeneral 对象
        // 这里假设 TweetGeneral 有一个构造函数接受 Tweet ID 和字符串数组
        // 根据 FlushToDisk.java 的实现，TweetGeneral 可能包含更多字段，请根据实际情况调整
        return new TweetGeneral(tt.get_tid(), null, null, tt.get_strings());
    }

    /**
     * 读取 InvertedIndex 中的关键词对应的 Tweet IDs
     *
     * @param keyword 关键词
     * @return 包含 Tweet IDs 的 HashSet，如果文件不存在则返回空集合
     * @throws IOException 如果读取文件失败
     */
    public static HashSet<Integer> read_tweet_ids_by_keyword_global(String keyword) throws IOException {
        // 假设全局倒排索引存储在 FlushToDisk.TWEETS 目录下的 InvertedIndex 文件夹中
        String invertedIndexPath = FlushToDisk.TWEETS + "/InvertedIndex/" + keyword + ".bin";
        File file = new File(invertedIndexPath);
        if (!file.exists()) {
            // 如果文件不存在，返回空集合
            return new HashSet<>();
        }
        Input input = new Input(new FileInputStream(invertedIndexPath));
        HashSet<Integer> tweetIds = kryo.readObject(input, HashSet.class);
        input.close();
        return tweetIds;
    }


}
