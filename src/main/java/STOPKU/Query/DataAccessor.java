package STOPKU.Query;

import STOPKU.indexing.Node;
import STOPKU.indexing.SpatialTweet;
import STOPKU.indexing.TweetGeneral;

import java.util.List;
import java.util.Map;
import java.util.Set;

public interface DataAccessor {
    // 获取节点对象，根据节点 ID
    Node getNodeById(int nodeId);

    // 获取包含指定关键词的推文 ID 集合
    Set<Integer> getTweetIdsByKeyword(String keyword);

    // 获取多个关键词对应的推文 ID 集合映射
    Map<String, Set<Integer>> getTweetIdsByKeywords(String[] keywords);

    // 根据推文 ID 获取推文对象
    TweetGeneral getTweetById(int tweetId);

    // 检查推文是否通过负面关键词测试
    boolean passNegativeTest(int tweetId, List<String[]> negKeywords);

    // 计算推文的空间得分
    double getSpatialScore(int tweetId, double lat, double lon, double alpha);

    // 根据 `SpatialTweet` 获取对应的叶节点
    Node getLeafNode(SpatialTweet tweet);

    // 获取推文的关键词及其对应的权重
    Map<String, Double> getTweetWeights(int tweetId);


    // 添加其他必要的方法来访问预加载的数据
}