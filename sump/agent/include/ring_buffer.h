#pragma once

#include <atomic>
#include <cstdint>
#include <cstddef>
#include <cstring>

namespace sump {

/**
 * Lock-free Single-Producer Single-Consumer (SPSC) ring buffer.
 * The NDK agent writes MetricSample structs here; a consumer thread
 * serialises them for ADB transport and SQLite persistence.
 *
 * Cache-line aligned head/tail to avoid false sharing.
 */
template<typename T>
class SpscRingBuffer {
public:
    explicit SpscRingBuffer(size_t capacity)
        : capacity_(capacity)
        , buffer_(new T[capacity])
        , head_(0)
        , tail_(0)
    {}

    ~SpscRingBuffer() {
        delete[] buffer_;
    }

    SpscRingBuffer(const SpscRingBuffer&) = delete;
    SpscRingBuffer& operator=(const SpscRingBuffer&) = delete;

    bool try_push(const T& item) {
        size_t head = head_.load(std::memory_order_relaxed);
        size_t next = (head + 1) % capacity_;
        if (next == tail_.load(std::memory_order_acquire)) {
            return false; // Full
        }
        buffer_[head] = item;
        head_.store(next, std::memory_order_release);
        return true;
    }

    bool try_pop(T& item) {
        size_t tail = tail_.load(std::memory_order_relaxed);
        if (tail == head_.load(std::memory_order_acquire)) {
            return false; // Empty
        }
        item = buffer_[tail];
        tail_.store((tail + 1) % capacity_, std::memory_order_release);
        return true;
    }

    size_t size() const {
        size_t head = head_.load(std::memory_order_acquire);
        size_t tail = tail_.load(std::memory_order_acquire);
        return (head >= tail) ? (head - tail) : (capacity_ - tail + head);
    }

    bool empty() const {
        return head_.load(std::memory_order_acquire) == tail_.load(std::memory_order_acquire);
    }

    size_t capacity() const { return capacity_; }

    void clear() {
        tail_.store(head_.load(std::memory_order_relaxed), std::memory_order_release);
    }

private:
    size_t capacity_;
    T* buffer_;
    alignas(64) std::atomic<size_t> head_;
    alignas(64) std::atomic<size_t> tail_;
};

} // namespace sump
